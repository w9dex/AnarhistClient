package dev.game.rotation;

import dev.game.rotation.modes.AimTrace;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public final class FunTimeDriver implements RotationDriver {

    private enum State { OUTSIDE, ATTACK, REVERSE }

    private static final int HISTORY = 48;

    private LivingEntity target;
    private boolean inRange;
    private boolean hitPhase;
    private float range = 3;

    private State state = State.OUTSIDE;
    private int holdTicks, holdFor;
    private float side = 1;
    private Vec3 point, pointGoal;
    private int pointTicks, pointFor;
    private float tremorYaw, tremorPitch, tremorGoalYaw, tremorGoalPitch, tremorRate = 0.2f;
    private int tremorLeft;

    private float velYaw, velPitch;
    private int lastTick = -1;
    private boolean lastReturning;

    private final long[] history = new long[HISTORY];
    private int historySize, historyAt;
    private int repeatsAllowed = 1, repeatsUsed, repeatWindow;

    public void setup(LivingEntity target, boolean inRange, boolean hitPhase, float range) {
        if (target != this.target) {
            point = pointGoal = null;
            state = State.OUTSIDE;
            holdTicks = holdFor = 0;
        }
        if (target != this.target) {
            seenSize = 0;
            rollProfile();
        }
        if (--profileLeft <= 0) rollProfile();
        this.target = target;
        this.inRange = inRange;
        this.hitPhase = hitPhase;
        this.range = range;
        if (target != null) trackTarget(target);
    }

    private float pShare = 1, pCarry = 1, pCap = 1, pJitter = 1, pTremor = 1;
    private float pPitchOut = 0.35f, pPitchIn = 0.75f, pPitchBand = 9, pPitchEdge = 0.7f;
    private float pLagMin = 1, pLagSpan = 1.4f, pExitSpread = 2.6f;
    private int pJoltMin = 2, pJoltSpan = 3, profileLeft;

    private void rollProfile() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        pShare = 0.8f + r.nextFloat() * 0.4f;
        pCarry = 0.7f + r.nextFloat() * 0.6f;
        pCap = 0.82f + r.nextFloat() * 0.33f;
        pJitter = 0.6f + r.nextFloat() * 0.8f;
        pTremor = 0.5f + r.nextFloat();
        pPitchOut = 0.2f + r.nextFloat() * 0.3f;
        pPitchIn = 0.55f + r.nextFloat() * 0.35f;
        pPitchBand = 5 + r.nextFloat() * 9;
        pPitchEdge = 0.35f + r.nextFloat() * 0.9f;
        pLagMin = 0.95f + r.nextFloat() * 0.3f;
        pLagSpan = 0.9f + r.nextFloat() * 0.6f;
        pExitSpread = 1.8f + r.nextFloat() * 1.8f;
        pJoltMin = 2 + r.nextInt(2);
        pJoltSpan = 1 + r.nextInt(3);
        profileLeft = 100 + r.nextInt(201);
    }

    private static float noisy(float base, float spread) {
        return base * (float) (1 + ThreadLocalRandom.current().nextGaussian() * spread);
    }

    private static final int SEEN = 12;
    private final AABB[] seen = new AABB[SEEN];
    private int seenAt, seenSize;
    private float lag = 1.6f, lagGoal = 1.6f;
    private int lagLeft;
    private int joltHold;
    private Vec3 lastMotion = Vec3.ZERO;
    private int lastHurt;

    private void trackTarget(LivingEntity target) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        seen[seenAt] = target.getBoundingBox();
        seenAt = (seenAt + 1) % SEEN;
        seenSize = Math.min(SEEN, seenSize + 1);

        if (--lagLeft <= 0) {
            lagGoal = Math.min(2.4f, pLagMin + r.nextFloat() * pLagSpan);
            lagLeft = 4 + r.nextInt(18);
        }

        Vec3 motion = target.position().subtract(target.xo, target.yo, target.zo);
        if (motion.lengthSqr() > 4) motion = lastMotion;
        boolean hurtNow = target.hurtTime > lastHurt;
        boolean jolt = hurtNow || motion.subtract(lastMotion).horizontalDistance() > 0.22 || Math.abs(motion.y - lastMotion.y) > 0.35;
        lastMotion = motion;
        lastHurt = target.hurtTime;

        if (jolt && joltHold <= 0) joltHold = pJoltMin + r.nextInt(pJoltSpan + 1);
        if (joltHold > 0) {
            joltHold--;
            lag = Math.min(SEEN - 2, lag + 1);
        } else {
            lag += (lagGoal - lag) * (lag > lagGoal + 0.5f ? 0.35f + r.nextFloat() * 0.35f : 0.08f + r.nextFloat() * 0.15f);
        }
    }

    private AABB seenBox(float ticks) {
        if (seenSize == 0) return target.getBoundingBox();
        ticks = Mth.clamp(ticks, 0, seenSize - 1);
        int whole = (int) ticks;
        float part = ticks - whole;
        AABB newer = seen[Math.floorMod(seenAt - 1 - whole, SEEN)];
        AABB older = seen[Math.floorMod(seenAt - 2 - whole, SEEN)];
        if (older == null || part == 0) return newer;
        return new AABB(Mth.lerp(part, newer.minX, older.minX), Mth.lerp(part, newer.minY, older.minY), Mth.lerp(part, newer.minZ, older.minZ),
                Mth.lerp(part, newer.maxX, older.maxX), Mth.lerp(part, newer.maxY, older.maxY), Mth.lerp(part, newer.maxZ, older.maxZ));
    }

    @Override
    public Rotation next(RotationContext ctx) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (ctx.tick() == 0 || ctx.tick() < lastTick || ctx.returning() != lastReturning) {
            velYaw = ctx.velocity().yaw();
            velPitch = ctx.velocity().pitch();
            holdTicks = holdFor = 0;
            point = pointGoal = null;
        }
        lastTick = ctx.tick();
        lastReturning = ctx.returning();

        if (ctx.returning() || target == null) {
            float share = Math.min(0.5f, 0.3f + ctx.distance() / 150f) * (0.85f + r.nextFloat() * 0.3f);
            return unrepeated(ctx.current(), follow(ctx.current(), ctx.target(), share, 0.25f, 35));
        }

        Vec3 eyes = ctx.player().getEyePosition();
        AABB real = target.getBoundingBox();
        AABB box = seenBox(hitPhase ? Math.min(lag, 1f) : lag);
        Rotation centre = RotationUtil.toLocation(eyes, box.getCenter());
        Rotation realCentre = RotationUtil.toLocation(eyes, real.getCenter());

        updateSide(ctx, centre);
        exit += (exitGoal - exit) * (0.18f + r.nextFloat() * 0.14f);
        if (--exitLeft <= 0) rollExit();

        Rotation current = ctx.current();
        Rotation desired;
        float share, carry, cap, pitchShare;
        if (!inRange) {
            state = State.OUTSIDE;
            tremor(noisy(2.2f, 0.25f) * pTremor, 0.4f * pTremor);
            desired = new Rotation(centre.yaw() + side * exit + tremorYaw, stillPitch(current, centre));
            share = noisy(0.32f, 0.2f) * pShare;
            carry = noisy(0.37f, 0.25f) * pCarry;
            cap = noisy(35, 0.12f) * pCap;
            pitchShare = pPitchOut;
        } else if (hitPhase || state == State.ATTACK && holdTicks < holdFor) {
            if (state != State.ATTACK) {
                state = State.ATTACK;
                holdTicks = 0;
                holdFor = 2 + r.nextInt(3);
                point = randomPoint();
                pointGoal = randomPoint();
                pointTicks = 0;
                pointFor = 1 + r.nextInt(2);
            }
            if (!hitPhase) holdTicks++;
            if (++pointTicks >= pointFor || point == null) {
                pointGoal = randomPoint();
                pointFor = 1 + r.nextInt(2);
                pointTicks = 0;
            }
            if (point == null) point = pointGoal;
            point = point.lerp(pointGoal, 0.5f + r.nextFloat() * 0.35f);
            Vec3 at = new Vec3(box.minX + box.getXsize() * point.x, box.minY + box.getYsize() * point.y, box.minZ + box.getZsize() * point.z);
            Rotation onBox = RotationUtil.toLocation(eyes, at);
            boolean landed = onBox(eyes, real, current);
            AABB pitchBox = hitPhase ? real : box;
            float minPitch = minimalPitch(eyes, pitchBox, at, current.pitch());
            float yaw, pitch;
            if (landed && hitPhase) {
                yaw = onBox.yaw() + (float) r.nextGaussian() * JITTER_YAW * pJitter;
                pitch = minPitch + (float) r.nextGaussian() * JITTER_PITCH * pJitter;
                if (!onBox(eyes, real, new Rotation(yaw, pitch))) {
                    yaw = onBox.yaw();
                    pitch = minPitch;
                }
            } else {
                yaw = onBox.yaw();
                pitch = minPitch;
            }
            if (hitPhase && !onBox(eyes, real, new Rotation(yaw, pitch))) pitch = onBox.pitch();
            if (hitPhase && !onBox(eyes, real, new Rotation(yaw, pitch))) {
                yaw = realCentre.yaw();
                pitch = realCentre.pitch();
            }
            desired = new Rotation(yaw, Mth.clamp(pitch, -90, 90));
            share = Math.min(1, (landed ? noisy(0.92f, 0.06f) : noisy(0.76f, 0.1f)) * (0.9f + 0.1f * pShare));
            carry = landed ? noisy(0.05f, 0.5f) : noisy(0.18f, 0.3f) * pCarry;
            cap = noisy(80, 0.08f) * Math.max(1, pCap);
            pitchShare = pPitchIn;
        } else {
            if (state != State.REVERSE) {
                state = State.REVERSE;
                rollExit();
            }
            tremor(noisy(1.3f, 0.25f) * pTremor, 0.25f * pTremor);
            desired = new Rotation(centre.yaw() + side * exit + tremorYaw, stillPitch(current, centre));
            share = noisy(0.46f, 0.18f) * pShare;
            carry = noisy(0.32f, 0.25f) * pCarry;
            cap = noisy(50, 0.12f) * pCap;
            pitchShare = pPitchOut;
        }
        return unrepeated(current, follow(current, desired, share, Mth.clamp(carry, 0, 0.8f), cap, pitchShare));
    }

    private float stillPitch(Rotation current, Rotation centre) {
        float band = pPitchBand;
        float pitch = Mth.clamp(current.pitch(), centre.pitch() - band, centre.pitch() + band) + tremorPitch;
        return Mth.clamp(pitch, -89.9f, 89.9f);
    }

    private float minimalPitch(Vec3 eyes, AABB box, Vec3 at, float currentPitch) {
        double edge = 0.08 + pPitchEdge * 0.12;
        double topY = Math.max(box.minY + edge, box.maxY - edge);
        double bottomY = Math.min(box.maxY - edge, box.minY + edge);
        float top = RotationUtil.toLocation(eyes, new Vec3(at.x, topY, at.z)).pitch();
        float bottom = RotationUtil.toLocation(eyes, new Vec3(at.x, bottomY, at.z)).pitch();
        return Mth.clamp(currentPitch, Math.min(top, bottom), Math.max(top, bottom));
    }

    private static final float JITTER_YAW = 1.1f, JITTER_PITCH = 0.22f;

    private float exit = 88.5f, exitGoal = 88.5f;
    private int exitLeft;

    private void rollExit() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        exitGoal = (float) (90.0 - Math.abs(r.nextGaussian()) * pExitSpread - r.nextDouble() * 1.4);
        exitLeft = 3 + r.nextInt(12);
    }

    private void updateSide(RotationContext ctx, Rotation centre) {
        Rotation camera = Rotation.fromPlayer(ctx.player());
        float off = centre.deltaYaw(camera);
        if (Math.abs(off) > 2.5f) side = Math.signum(off);
    }

    private boolean onBox(Vec3 eyes, AABB box, Rotation rotation) {
        AABB inner = box.deflate(0.07);
        if (box.contains(eyes)) return true;
        Vec3 look = AimTrace.getVectorForRotation(rotation.pitch(), rotation.yaw());
        return inner.clip(eyes, eyes.add(look.scale(range + 0.5))).isPresent();
    }

    private static Vec3 randomPoint() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return new Vec3(0.22 + r.nextDouble() * 0.56, 0.18 + r.nextDouble() * 0.7, 0.22 + r.nextDouble() * 0.56);
    }

    private void tremor(float yaw, float pitch) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (--tremorLeft <= 0) {
            tremorGoalYaw = (float) r.nextGaussian() * yaw;
            tremorGoalPitch = (float) r.nextGaussian() * pitch;
            tremorRate = 0.15f + r.nextFloat() * 0.3f;
            tremorLeft = 1 + r.nextInt(5);
        }
        tremorYaw += (tremorGoalYaw - tremorYaw) * tremorRate;
        tremorPitch += (tremorGoalPitch - tremorPitch) * tremorRate;
    }

    private Rotation follow(Rotation current, Rotation desired, float share, float carry, float cap) {
        return follow(current, desired, share, carry, cap, 1);
    }

    private Rotation follow(Rotation current, Rotation desired, float share, float carry, float cap, float pitchShare) {
        float errYaw = current.deltaYaw(desired);
        float errPitch = current.deltaPitch(desired);
        float stepYaw = Mth.clamp(velYaw * carry + errYaw * share * (1 - carry), -cap, cap);
        float pitchCap = cap * 0.75f * Math.min(1, pitchShare + 0.2f);
        float stepPitch = Mth.clamp(velPitch * carry + errPitch * Math.min(1, share * pitchShare) * (1 - carry), -pitchCap, pitchCap);
        if (Math.abs(stepYaw) > Math.abs(errYaw) && Math.signum(stepYaw) == Math.signum(errYaw)) stepYaw = errYaw;
        if (Math.abs(stepPitch) > Math.abs(errPitch) && Math.signum(stepPitch) == Math.signum(errPitch)) stepPitch = errPitch;
        velYaw = stepYaw;
        velPitch = stepPitch;
        return new Rotation(current.yaw() + stepYaw, Mth.clamp(current.pitch() + stepPitch, -90, 90));
    }

    private Rotation unrepeated(Rotation current, Rotation raw) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double gcd = Rotation.gcdFactor();
        if (gcd < 1e-6) return raw;
        double wantYaw = Mth.wrapDegrees(raw.yaw() - current.yaw()) / gcd + carryYaw;
        double wantPitch = (raw.pitch() - current.pitch()) / gcd + carryPitch;
        int stepsYaw = (int) Math.round(wantYaw);
        int stepsPitch = (int) Math.round(wantPitch);
        carryYaw = stepsYaw == 0 || Math.signum(wantYaw - stepsYaw) == Math.signum(stepsYaw) ? (wantYaw - stepsYaw) * 0.85 : 0;
        carryPitch = stepsPitch == 0 || Math.signum(wantPitch - stepsPitch) == Math.signum(stepsPitch) ? (wantPitch - stepsPitch) * 0.85 : 0;
        boolean small = Math.abs(stepsYaw) <= 2 && Math.abs(stepsPitch) <= 2;

        if (--repeatWindow <= 0) {
            repeatsAllowed = r.nextInt(3);
            repeatsUsed = 0;
            repeatWindow = 60 + r.nextInt(120);
        }
        if ((stepsYaw != 0 || stepsPitch != 0) && seen(key(stepsYaw, stepsPitch))) {
            if (repeatsUsed < repeatsAllowed && r.nextFloat() < 0.3f) {
                repeatsUsed++;
            } else {
                boolean left = r.nextBoolean();
                int[][] tries = {{left ? 1 : -1, 0}, {left ? -1 : 1, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
                int from = r.nextInt(4) + 4;
                for (int i = 0; i < tries.length; i++) {
                    int[] d = i < 2 ? tries[i] : tries[2 + (from - 4 + i - 2) % 8];
                    int y = stepsYaw + d[0], p = stepsPitch + d[1];
                    if (small && (Math.abs(y) > 2 || Math.abs(p) > 2)) continue;
                    if ((y != 0 || p != 0) && !seen(key(y, p))) {
                        stepsYaw = y;
                        stepsPitch = p;
                        break;
                    }
                }
            }
        }
        if (stepsYaw != 0 || stepsPitch != 0) remember(key(stepsYaw, stepsPitch));
        return new Rotation(current.yaw() + (float) (stepsYaw * gcd), Mth.clamp(current.pitch() + (float) (stepsPitch * gcd), -90, 90));
    }

    private double carryYaw, carryPitch;

    private static long key(int yaw, int pitch) {
        return ((long) yaw << 32) ^ (pitch & 0xffffffffL);
    }

    private boolean seen(long key) {
        for (int i = 0; i < historySize; i++) if (history[i] == key) return true;
        return false;
    }

    private void remember(long key) {
        history[historyAt] = key;
        historyAt = (historyAt + 1) % HISTORY;
        historySize = Math.min(HISTORY, historySize + 1);
    }
}
