package dev.features.combat.aura.neural;

import dev.game.rotation.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public final class NeuralRotation {

    private static final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();

    private static Rotation output;
    public static volatile LivingEntity activeTarget;

    public static Rotation output() {
        return output;
    }

    private static void emit(Rotation r) {
        output = r;
    }

    private static final float MAX_STEP = 90.0F;
    private static final double VIRTUAL_DISTANCE = 5.0;
    private static final int MAX_RETURN_TICKS = 40;

    private static final float[] in = new float[NeuralFeatures.SIZE];
    private static final float[] out = new float[2];
    private static final float[] step = new float[2];

    private static boolean used;
    private static int returnTicks;
    private static float returnStrength = 1F;

    private static float driftYaw, driftPitch;
    private static float biasLat, biasUp;
    private static final float[] smoothRes = new float[2];
    private static float overK = 1F, gainScale = 1F, noiseYaw, noisePitch;
    private static float styleTempo = 1F;
    private static boolean styleJab;
    private static float prevSignYaw;
    private static float prevIdealYaw, prevIdealPitch, trackYaw, trackPitch;
    private static boolean hasPrevIdeal;
    private static float carryYaw, carryPitch;
    private static float pitchMismatch;
    private static float smoothIdealPitch;

    public static final int SIGMA_BINS = 5;
    private static final float[] SIGMA_EDGES = {2F, 6F, 15F, 40F};
    private static volatile float[] sigma = defaultSigma();

    public static float[] defaultSigma() {
        return new float[]{0.10F, 0.18F, 0.35F, 0.60F, 0.90F, 0.07F, 0.12F, 0.22F, 0.40F, 0.60F};
    }

    public static void setSigma(float[] s) {
        sigma = s;
    }

    public static String encodeSigma(float[] s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length; i++) sb.append(i == 0 ? "" : ",").append(String.format(java.util.Locale.ROOT, "%.4f", s[i]));
        return sb.toString();
    }

    public static float[] decodeSigma(String s) {
        float[] d = defaultSigma();
        if (s == null) return d;
        try {
            String[] p = s.split(",");
            if (p.length != d.length) return d;
            float[] r = new float[d.length];
            for (int i = 0; i < r.length; i++) r[i] = Mth.clamp(Float.parseFloat(p[i]), 0.02F, 3F);
            return r;
        } catch (NumberFormatException e) {
            return d;
        }
    }

    public static int sigmaBin(float errDeg) {
        int b = 0;
        while (b < SIGMA_EDGES.length && errDeg > SIGMA_EDGES[b]) b++;
        return b;
    }

    private static float smooth(float x, float lo, float hi) {
        float t = Mth.clamp((x - lo) / (hi - lo), 0F, 1F);
        return t * t * (3F - 2F * t);
    }
    private static int lastTargetId = Integer.MIN_VALUE;
    private static int reactionLeft;

    private NeuralRotation() {
    }

    private static volatile java.io.PrintWriter debugOut;
    private static int debugTick;

    public static synchronized void setDebug(boolean on) {
        if (on == (debugOut != null)) return;
        if (on) {
            try {
                java.nio.file.Files.createDirectories(NeuralPaths.DIR);
                debugOut = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(NeuralPaths.DIR.resolve("debug.csv")));
                debugOut.println("tick,target,dist,errYaw,errPitch,eYawAdj,ePitchAdj,prevStepYaw,evYaw,baseYaw,resYaw,shapedYaw,finalYaw,appliedYaw,basePitch,resPitch,onTarget,dead,tempo,overK,noiseYaw,appliedPitch,targetSpeedBps");
                debugTick = 0;
            } catch (java.io.IOException e) {
                debugOut = null;
            }
            try {
                wireOut = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(NeuralPaths.DIR.resolve("wire.csv")));
                wireOut.println("tick,kind,yaw,pitch,aura");
            } catch (java.io.IOException e) {
                wireOut = null;
            }
        } else {
            java.io.PrintWriter w = debugOut;
            debugOut = null;
            if (w != null) w.close();
            w = wireOut;
            wireOut = null;
            if (w != null) w.close();
        }
    }

    private static volatile java.io.PrintWriter wireOut;

    public static synchronized void wireLog(int tick, char kind, float yaw, float pitch) {
        java.io.PrintWriter w = wireOut;
        if (w == null) return;
        w.println(tick + "," + kind + "," + yaw + "," + pitch + "," + (NeuralMc.rotating() ? 1 : 0));
        if ((tick & 63) == 0) w.flush();
    }

    public static boolean isDebug() {
        return debugOut != null;
    }

    private static synchronized void debugLog(String line) {
        java.io.PrintWriter w = debugOut;
        if (w != null) w.println(line);
    }

    public static boolean isAvailable() {
        return OnnxSession.isReady();
    }

    public static void reset() {
        used = false;
        returnTicks = 0;
        driftYaw = 0F;
        driftPitch = 0F;
        lastTargetId = Integer.MIN_VALUE;
        reactionLeft = 0;
        noiseYaw = 0F;
        noisePitch = 0F;
        overK = 1F;
        styleTempo = 1F;
        styleJab = false;
        freezeTicks = 0;
        freezeCooldown = 0;
        hasPrevIdeal = false;
        holdYaw = 0;
        holdPitch = 0;
        carryYaw = 0F;
        carryPitch = 0F;
        styleKYaw = styleBrakeYaw = styleKPitch = styleBrakePitch = 1F;
    }

    public static void syncPitch(float pitch) {
        smoothIdealPitch = pitch;
        prevIdealPitch = 0F;
        carryPitch = 0F;
    }

    private static float refYaw() {
        return NeuralMc.cameraYaw();
    }

    private static float refPitch() {
        return NeuralMc.cameraPitch();
    }

    private static float styleKYaw = 1F, styleBrakeYaw = 1F, styleKPitch = 1F, styleBrakePitch = 1F;
    private static final float[] tmpParams = new float[6];

    private static float softCapYaw = 26F;
    private static float capJit;

    private static void rollStyleShape(ThreadLocalRandom rnd) {
        softCapYaw = 20F + rnd.nextFloat() * 12F;
        styleKYaw = 0.80F + rnd.nextFloat() * 0.40F;
        styleBrakeYaw = 0.70F + rnd.nextFloat() * 0.60F;
        styleKPitch = 0.82F + rnd.nextFloat() * 0.34F;
        styleBrakePitch = 0.75F + rnd.nextFloat() * 0.50F;
    }

    private static void shape(float eYaw, float ePitch, float strength) {
        float s = Mth.clamp(strength, 0F, 1F);
        float[] p = NeuralFeatures.baseParams;
        tmpParams[0] = p[0] * styleKYaw;
        tmpParams[1] = p[1] * styleBrakeYaw;
        tmpParams[2] = p[2] * styleBrakeYaw;
        tmpParams[3] = p[3] * styleKPitch;
        tmpParams[4] = p[4] * styleBrakePitch;
        tmpParams[5] = p[5] * styleBrakePitch;
        NeuralFeatures.baseline(eYaw, in[NeuralFeatures.F_HIST_START] * 30F, in[NeuralFeatures.F_EV_YAW] * 10F,
                ePitch, in[NeuralFeatures.F_HIST_START + 1] * 30F, in[NeuralFeatures.F_EV_YAW + 1] * 10F, base, tmpParams);
        float wY = 1F - 0.9F * smooth(Math.abs(eYaw), 25F, 70F);
        float wP = (1F - 0.9F * smooth(Math.abs(ePitch), 20F, 55F)) * (1F - smooth(pitchMismatch, 3F, 12F));
        float dy = base[0] + limitResidual(out[0] * NeuralFeatures.LABEL_SCALE * s * wY, base[0], eYaw);
        float dp = base[1] + limitResidual(out[1] * NeuralFeatures.LABEL_SCALE * s * wP, base[1], ePitch);
        float cap = 1.05F + Math.max(0F, overK - 1F) * 3.0F;
        step[0] = guard(dy, eYaw, 0.03F, cap);
        step[1] = guard(dp, ePitch, 0.02F, cap);
    }

    private static final float[] base = new float[2];

    private static float limitResidual(float r, float b, float err) {
        float sgn = b >= 0F ? 1F : -1F;
        float mag = Math.abs(b);
        float along = r * sgn;
        float brake = (0.45F * mag + 0.15F) * (1F - smooth(Math.abs(err), 8F, 20F));
        along = Mth.clamp(along, -brake, 0.8F * mag + 1.5F);
        return along * sgn;
    }

    private static float guard(float d, float err, float minFrac, float maxMul) {
        float ae = Math.abs(err);
        if (ae > 2.0F) {
            float min = ae * minFrac;
            float dir = Math.signum(err);
            float along = d * dir;
            if (along < min) along = min;
            float max = ae * maxMul + 1.5F;
            if (along > max) along = max;
            d = along * dir;
        }
        return Mth.clamp(d, -MAX_STEP, MAX_STEP);
    }

    private static int freezeTicks, freezeCooldown;
    private static final float[] humanBuf = new float[2];

    private static void humanize(float dy, float dp, double errMag, ThreadLocalRandom rnd) {
        if (freezeCooldown > 0) freezeCooldown--;
        boolean freezing = false;
        if (freezeTicks > 0) {
            freezeTicks--;
            freezing = true;
        }
        if (freezing) {
            dy *= 0.5F;
            dp *= 0.5F;
        } else if (rnd.nextFloat() < 0.07F) {
            float jerk = 0.15F + rnd.nextFloat() * 0.35F;
            dy += (float) rnd.nextGaussian() * jerk;
            dp += (float) rnd.nextGaussian() * jerk * 0.6F;
        }
        humanBuf[0] = dy;
        humanBuf[1] = dp;
    }

    private static int holdYaw, holdPitch;
    private static void humanGate(float dy, float dp, float eYaw, float ePitch, float halfH, ThreadLocalRandom rnd) {
        float ay = Math.abs(eYaw), ap = Math.abs(ePitch);
        float g = 1F - smooth(Math.max(ay, ap), 10F, 26F);
        if (holdYaw > 0) { holdYaw--; dy = 0F; }
        if (holdPitch > 0) { holdPitch--; dp = 0F; }
        if (g > 0.02F) {
            float u = rnd.nextFloat();
            if (u < 0.11F * g) {
                dy = 0F; dp = 0F;
                holdYaw = rnd.nextFloat() < 0.4F ? 1 + rnd.nextInt(2) : 0;
                holdPitch = holdYaw;
            } else {
                if (rnd.nextFloat() < 0.07F * g) { dy = 0F; holdYaw = rnd.nextFloat() < 0.4F ? 1 : 0; }
                if (rnd.nextFloat() < 0.10F * g) { dp = 0F; holdPitch = rnd.nextFloat() < 0.4F ? 1 : 0; }
            }
            boolean okY = NeuralFeatures.lastYawDelta() * eYaw >= 0F;
            boolean okP = NeuralFeatures.lastPitchDelta() * ePitch >= 0F;
            float pAwayY = okY ? (ay < 2F ? 0F : 0.03F * (1F - smooth(ay, 2F, 20F))) * g : 0F;
            if (dy != 0F && rnd.nextFloat() < pAwayY) dy = -Math.signum(eYaw) * Math.abs(dy) * (0.1F + 0.3F * rnd.nextFloat());
            float pAwayP = okP ? (ap < 1F ? 0F : 0.03F * (1F - smooth(ap, 1F, 16F))) * g : 0F;
            if (dp != 0F && rnd.nextFloat() < pAwayP) dp = -Math.signum(ePitch) * Math.abs(dp) * (0.1F + 0.3F * rnd.nextFloat());
            float gj = 0.4F + 0.6F * g;
            float jit = (float) Math.exp(rnd.nextGaussian() * 0.15 * gj);
            dy *= jit;
            dp *= (float) Math.exp(rnd.nextGaussian() * 0.15 * gj);
            float pitchDead = smooth(ap, 0.15F * halfH, 0.6F * halfH);
            dp *= (0.55F + 0.45F * pitchDead) * (1F - 0.3F * g);
        }
        if (g <= 0.02F) {
            dy *= (float) Math.exp(rnd.nextGaussian() * 0.11);
            dp *= (float) Math.exp(rnd.nextGaussian() * 0.11);
        }
        float capY = ay * 1.0F + 0.35F, capP = ap * 1.0F + 0.25F;
        if (Math.signum(dy) == Math.signum(eYaw) && Math.abs(dy) > capY && ay < 20F) dy = Math.signum(dy) * capY;
        if (Math.signum(dp) == Math.signum(ePitch) && Math.abs(dp) > capP && ap < 15F) dp = Math.signum(dp) * capP;
        humanBuf[0] = dy;
        humanBuf[1] = dp;
    }

    private static void updateDrift(ThreadLocalRandom rnd) {
        driftYaw = driftYaw * 0.92F + (float) rnd.nextGaussian() * 0.22F;
        driftPitch = driftPitch * 0.92F + (float) rnd.nextGaussian() * 0.12F;
        driftYaw = Mth.clamp(driftYaw, -1.6F, 1.6F);
        driftPitch = Mth.clamp(driftPitch, -0.9F, 0.9F);
    }

    public static boolean update(LivingEntity target, float strength) {
        output = null;
        if (target == null || mc.player == null) return false;
        if (!NeuralFeatures.build(target, null, in)) return false;
        if (!OnnxSession.isReady() || !OnnxSession.run(in, out)) {
            out[0] = 0F;
            out[1] = 0F;
        }
        if (rawMode) return updateRaw(target);
        for (int k = 0; k < 2; k++) {
            if (!Float.isFinite(out[k])) out[k] = 0F;
            out[k] = Mth.clamp(out[k], -2.5F, 2.5F);
            smoothRes[k] = 0.25F * smoothRes[k] + 0.75F * out[k];
            out[k] = smoothRes[k];
        }

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        if (target.getId() != lastTargetId) {
            smoothRes[0] = 0F;
            smoothRes[1] = 0F;
            lastTargetId = target.getId();
            reactionLeft = rnd.nextInt(0, 2);
            driftYaw = 0F;
            driftPitch = 0F;
            overK = rnd.nextFloat() < 0.55F ? 1F + rnd.nextFloat() * 0.28F : 1F - rnd.nextFloat() * 0.05F;
            styleTempo = 0.72F + rnd.nextFloat() * 0.66F;
            styleJab = overK > 1.08F && rnd.nextFloat() < 0.6F;
            rollStyleShape(rnd);
            prevSignYaw = Math.signum(NeuralFeatures.errYaw);
            hasPrevIdeal = false;
            carryYaw = 0F;
            carryPitch = 0F;
            trackYaw = 0F;
            trackPitch = 0F;
            biasLat =(rnd.nextFloat() - 0.5F) * 0.3F * target.getBbWidth();
            biasUp = (rnd.nextFloat() * 0.3F - 0.1F) * target.getBbHeight();
        }
        HumanPolicy policy = HumanPolicy.get();
        if (policy != null) {
            if (target.getId() != policyTarget) {
                policyTarget = target.getId();
                policy.resetTrack();
            }
            Rotation r = policyStep(policy, in[9] - in[23], in[10] - in[24], in[5] * 6F, target);
                        emit(r);
            used = true;
            returnStrength = 1F;
            returnTicks = 0;
            return true;
        }
        updateDrift(rnd);

        Vec3 eyePos = mc.player.getEyePosition();
        AABB tb = target.getBoundingBox();
        double th = tb.maxY - tb.minY;
        float horizC = (float) Math.hypot(target.getX() - eyePos.x, target.getZ() - eyePos.z);
        float closeW = 1F - smooth(horizC, 0.9F, 2.6F);
        double aimY = tb.minY + th * 0.5;
        double comfy = Mth.clamp(eyePos.y, tb.minY + th * 0.5, tb.maxY - th * 0.12);
        aimY += (comfy - aimY) * 0.9F;
        float aimPitchErr = -(float) Math.toDegrees(Math.atan2(aimY - eyePos.y, Math.max(horizC, 0.3F))) - NeuralMc.pitch();
        aimPitchErr = Mth.clamp(aimPitchErr, -180F, 180F);
        float rawIdealPitch = NeuralMc.pitch() + aimPitchErr;
        float slew = 5F + 9F * smooth(horizC, 0.6F, 2.5F);
        if (!hasPrevIdeal) smoothIdealPitch = rawIdealPitch;
        else smoothIdealPitch += Mth.clamp(rawIdealPitch - smoothIdealPitch, -slew, slew);
        aimPitchErr = Mth.clamp(smoothIdealPitch - NeuralMc.pitch(), -180F, 180F);
        pitchMismatch = Math.abs(NeuralFeatures.errPitch - aimPitchErr);
        in[NeuralFeatures.F_EV_YAW + 1] = (hasPrevIdeal ? aimPitchErr - prevIdealPitch : 0F) / 10F;
        prevIdealPitch = aimPitchErr;
        hasPrevIdeal = true;

        double dist = Math.max(0.6, mc.player.distanceTo(target));
        float halfW = Mth.clamp((float) Math.toDegrees(Math.atan2(target.getBbWidth() * 0.5, dist)), 1F, 18F);
        float halfH = Mth.clamp((float) Math.toDegrees(Math.atan2(target.getBbHeight() * 0.5, dist)), 1F, 22F);
        boolean onTarget = NeuralMc.rayTraceEntity(NeuralMc.yaw(), NeuralMc.pitch(), 6.0, target);
        float offScale = onTarget ? 1F : 0.3F;
        float biasYawDeg = Mth.clamp((float) Math.toDegrees(Math.atan2(biasLat, dist)), -6F, 6F);
        float biasPitchDeg = Mth.clamp(-(float) Math.toDegrees(Math.atan2(biasUp, dist)), -6F, 6F);
        float offYaw = offScale * (biasYawDeg + Mth.clamp(driftYaw, -0.4F * halfW, 0.4F * halfW));
        float offPitch = offScale * (biasPitchDeg + Mth.clamp(driftPitch, -0.3F * halfH, 0.3F * halfH));

        float eYaw = NeuralFeatures.errYaw + offYaw;
        float ePitch = aimPitchErr + offPitch;
        eYaw *= 1F + (overK - 1F) * smooth(Math.abs(eYaw), 1.5F, 25F);
        ePitch *= 1F + (overK - 1F) * 0.5F * smooth(Math.abs(ePitch), 1.5F, 20F);

        float signYaw = Math.signum(eYaw);
        boolean crossed = styleJab && signYaw != 0F && prevSignYaw != 0F && signYaw != prevSignYaw;
        if (signYaw != 0F) prevSignYaw = signYaw;

        shape(eYaw, ePitch, strength);
        float dy = step[0];
        float dp = step[1];
        if (crossed) {
            dy += eYaw * (0.25F + rnd.nextFloat() * 0.25F);
            dp += ePitch * (0.15F + rnd.nextFloat() * 0.20F);
            styleJab = false;
        }

        gainScale = Mth.clamp(gainScale + (float) rnd.nextGaussian() * 0.01F - 0.05F * (gainScale - 1F), 0.94F, 1.06F);
        float errMagT = (float) Math.hypot(eYaw, ePitch);
        float tempoEff = styleTempo < 1F ? 1F - (1F - styleTempo) * (1F - smooth(errMagT, 8F, 25F)) : styleTempo;
        dy *= tempoEff * gainScale;
        dp *= tempoEff * gainScale;

        double rr = Math.hypot(eYaw / Math.max(halfW, 0.3F), ePitch / Math.max(halfH, 0.3F));
        float dead = onTarget ? 0.55F + 0.45F * smooth((float) rr, 0.2F, 0.6F) : 1F;
        dy *= dead;
        dp *= dead;

        int bin = sigmaBin((float) Math.hypot(eYaw, ePitch));
        noiseYaw = 0.6F * noiseYaw + 0.8F * (float) rnd.nextGaussian() * sigma[bin];
        noisePitch = 0.6F * noisePitch + 0.8F * (float) rnd.nextGaussian() * sigma[SIGMA_BINS + bin];
        float noiseCapY = 0.25F * Math.abs(dy) + 0.5F;
        float noiseCapP = 0.25F * Math.abs(dp) + 0.4F;
        dy += Mth.clamp(noiseYaw * 0.8F, -noiseCapY, noiseCapY);
        dp += Mth.clamp(noisePitch * 0.8F, -noiseCapP, noiseCapP);

        if (reactionLeft > 0 && NeuralFeatures.angleErrorTo(target) > 8F) {
            reactionLeft--;
            dy *= 0.25F;
            dp *= 0.25F;
        }

        humanize(dy, dp, Math.hypot(eYaw, ePitch), rnd);
        dy = humanBuf[0];
        dp = humanBuf[1];

        humanGate(dy, dp, eYaw, ePitch, halfH, rnd);
        dy = humanBuf[0];
        dp = humanBuf[1];

        float ly = NeuralFeatures.lastYawDelta(), lp = NeuralFeatures.lastPitchDelta();
        float sY = 0.45F * (1F - smooth(Math.abs(dy), 5F, 14F));
        float sP = 0.45F * (1F - smooth(Math.abs(dp), 3F, 9F));
        dy = dy * (1F - sY) + ly * sY;
        dp = dp * (1F - sP) + lp * sP;

        float capT = smooth(horizC, 0.6F, 2.5F);
        float capYaw = 40F + 25F * capT;
        float capPitch = 24F + 16F * capT;
        capJit = Mth.clamp(0.8F * capJit + 0.2F * (float) ThreadLocalRandom.current().nextGaussian() * 0.6F, -0.35F, 0.35F);
        float sc = Math.min(softCapYaw * (1F + capJit), capYaw);
        if (Math.abs(dy) > 0.5F * sc) {
            float h = 0.5F * sc;
            dy = Math.signum(dy) * (h + h * (float) Math.tanh((Math.abs(dy) - h) / h));
        }
        dy = Mth.clamp(dy, -capYaw, capYaw);
        dp = Mth.clamp(dp, -capPitch, capPitch);

        float cy = NeuralMc.yaw();
        float cp = NeuralMc.pitch();
        float wantY = dy + carryYaw, wantP = dp + carryPitch;
        float ty = NeuralMc.applyGCD(cy + wantY, cy);
        float tp = Mth.clamp(NeuralMc.applyGCD(cp + wantP, cp), -90F, 90F);
        carryYaw = Mth.clamp(wantY - (ty - cy), -0.8F, 0.8F);
        carryPitch = Mth.clamp(wantP - (tp - cp), -0.8F, 0.8F);

        if (debugOut != null) {
            debugLog(String.format(java.util.Locale.ROOT,
                    "%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f",
                    debugTick++, target.getId(), dist, NeuralFeatures.errYaw, NeuralFeatures.errPitch, eYaw, ePitch,
                    in[NeuralFeatures.F_HIST_START] * 30F, in[NeuralFeatures.F_EV_YAW] * 10F, base[0], out[0] * NeuralFeatures.LABEL_SCALE,
                    step[0], dy, ty - cy, base[1], out[1] * NeuralFeatures.LABEL_SCALE, onTarget ? 1 : 0, dead, styleTempo, overK,
                    noiseYaw, tp - cp, target.getDeltaMovement().horizontalDistance() * 20.0));
        }
                emit(new Rotation(ty, tp));
        used = true;
        returnStrength = Mth.clamp(strength, 0F, 1F);
        returnTicks = 0;
        return true;
    }

    private static final float[] pol = new float[2];
    private static int policyTarget = Integer.MIN_VALUE;

    private static Rotation policyStep(HumanPolicy policy, float lat, float fwd, float dist, LivingEntity target) {
        float eYaw = NeuralFeatures.errYaw, ePitch = NeuralFeatures.errPitch;
        float s1y = NeuralFeatures.lastYawDelta(), s1p = NeuralFeatures.lastPitchDelta();
        float s2y = NeuralFeatures.prevYawDelta(), s2p = NeuralFeatures.prevPitchDelta();
        float mY = NeuralFeatures.errVelValid ? NeuralFeatures.errVelYaw + s1y : 0F;
        float mP = NeuralFeatures.errVelValid ? NeuralFeatures.errVelPitch + s1p : 0F;
        policy.step(eYaw, ePitch, s1y, s1p, s2y, s2p, mY, mP, lat, fwd, dist, pol);

        float cy = NeuralMc.yaw();
        float cp = NeuralMc.pitch();
        float wantY = pol[0] + carryYaw, wantP = pol[1] + carryPitch;
        float ty = NeuralMc.applyGCD(cy + wantY, cy);
        float tp = Mth.clamp(NeuralMc.applyGCD(cp + wantP, cp), -90F, 90F);
        carryYaw = Mth.clamp(wantY - (ty - cy), -0.8F, 0.8F);
        carryPitch = Mth.clamp(wantP - (tp - cp), -0.8F, 0.8F);
        if (debugOut != null) {
            boolean on = target != null && NeuralMc.rayTraceEntity(cy, cp, 6.0, target);
            debugLog(String.format(java.util.Locale.ROOT,
                    "%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%.2f,%.2f,%.2f,%.2f,%.2f,%d,%d,%.2f,%.2f,%.2f,%.2f,%.2f",
                    debugTick++, target == null ? -1 : target.getId(), dist, eYaw, ePitch, eYaw, ePitch,
                    s1y, mY, pol[0], policy.debugRow(), pol[0], pol[0], ty - cy, pol[1], mP, on ? 1 : 0, policy.debugSegLen(),
                    0F, 0F, 0F, tp - cp, target == null ? 0.0 : target.getDeltaMovement().horizontalDistance() * 20.0));
        }
        return new Rotation(ty, tp);
    }

    public static volatile boolean rawMode;

    private static boolean updateRaw(LivingEntity target) {
        if (target.getId() != lastTargetId) {
            lastTargetId = target.getId();
            carryYaw = 0F;
            carryPitch = 0F;
            hasPrevIdeal = false;
        }
        float[] o = new float[2];
        NeuralFeatures.baselineFromFeatures(in, 0, o);
        float ry = out[0], rp = out[1];
        if (!Float.isFinite(ry)) ry = 0F;
        if (!Float.isFinite(rp)) rp = 0F;
        float dy = o[0] + ry * NeuralFeatures.LABEL_SCALE;
        float dp = o[1] + rp * NeuralFeatures.LABEL_SCALE;
        float cy = NeuralMc.yaw();
        float cp = NeuralMc.pitch();
        float wantY = dy + carryYaw, wantP = dp + carryPitch;
        float ty = NeuralMc.applyGCD(cy + wantY, cy);
        float tp = Mth.clamp(NeuralMc.applyGCD(cp + wantP, cp), -90F, 90F);
        carryYaw = Mth.clamp(wantY - (ty - cy), -0.8F, 0.8F);
        carryPitch = Mth.clamp(wantP - (tp - cp), -0.8F, 0.8F);
        emit(new Rotation(ty, tp));
        used = true;
        returnStrength = 1F;
        returnTicks = 0;
        return true;
    }

    public static boolean wantsReturn() {
        return used && (HumanPolicy.peek() != null || OnnxSession.isReady());
    }

    public static float returnDoneDelta() {
        return HumanPolicy.peek() != null ? 2F : 1F;
    }

    public static void finishReturn() {
        used = false;
        returnTicks = 0;
    }

    public static Rotation returnStep() {
        HumanPolicy policy = HumanPolicy.peek();
        if (mc.player == null || (policy == null && !OnnxSession.isReady()) || ++returnTicks > MAX_RETURN_TICKS) return null;

        LivingEntity active = activeTarget;
        if (active != null && active.isAlive()) {
            finishReturn();
            return null;
        }

        float refYaw = refYaw(), refPitch = refPitch();
        Vec3 aim = NeuralFeatures.pointAlong(refYaw, refPitch, VIRTUAL_DISTANCE);
        if (policy != null) {
            if (!NeuralFeatures.build(null, aim, in)) return null;
            return policyStep(policy, 0F, 0F, (float) VIRTUAL_DISTANCE, null);
        }

        if (returnTicks == 1) rollStyleShape(ThreadLocalRandom.current());
        if (!NeuralFeatures.build(null, aim, in) || !OnnxSession.run(in, out)) return null;

        float cy = NeuralMc.yaw();
        float cp = NeuralMc.pitch();
        float eY = Mth.wrapDegrees(refYaw - cy);
        float eP = refPitch - cp;

        pitchMismatch = 0F;
        shape(eY, eP, returnStrength);
        float dy = step[0], dp = step[1];
        humanize(dy, dp, Math.hypot(eY, eP), ThreadLocalRandom.current());
        dy = humanBuf[0];
        dp = humanBuf[1];

        if (Math.hypot(eY, eP) < 0.6) {
            dy = eY;
            dp = eP;
        } else {
            if (Math.signum(dy) == Math.signum(eY) && Math.abs(dy) > Math.abs(eY)) dy = eY;
            if (Math.signum(dp) == Math.signum(eP) && Math.abs(dp) > Math.abs(eP)) dp = eP;
        }

        float ty = NeuralMc.applyGCD(cy + dy, cy);
        float tp = Mth.clamp(NeuralMc.applyGCD(cp + dp, cp), -90F, 90F);
        return new Rotation(ty, tp);
    }
}
