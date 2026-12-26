package dev.features.combat.aura.neural;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class NeuralFeatures {

    private static final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();

    public static final int VERSION = 3;
    public static final int HISTORY = 8;
    public static final int SIZE = 68;
    public static final float LABEL_SCALE = 20.0F;

    public static final String MODEL_KIND = "residual6";
    public static final float BASE_CAP = 70.0F;

    private static float baseAxis(float err, float prev, float ev, float k, float dec, float acc) {
        float ae = Math.abs(err);
        float dir = Math.signum(err);
        float target = Mth.clamp(ev + prev, -25F, 25F);
        float step;
        if (ae < 1e-3F) {
            step = 0F;
        } else {
            float v = Math.min(k * ae, (float) Math.sqrt(2.0 * dec * ae));
            float ps = prev * dir;
            float along = ps + Mth.clamp(v - ps, -acc, acc);
            step = Math.max(along, 0F) * dir;
        }
        return Mth.clamp(step + 0.7F * target, -BASE_CAP, BASE_CAP);
    }

    public static void baseline(float eYaw, float prevYaw, float evYaw,
                                float ePitch, float prevPitch, float evPitch, float[] out) {
        baseline(eYaw, prevYaw, evYaw, ePitch, prevPitch, evPitch, out, baseParams);
    }

    public static volatile float[] baseParams = defaultBaseParams();

    public static float[] defaultBaseParams() {
        return new float[]{0.72F, 13.0F, 19.0F, 0.58F, 9.0F, 13.0F};
    }

    public static void baseline(float eYaw, float prevYaw, float evYaw,
                                float ePitch, float prevPitch, float evPitch, float[] out, float[] p) {
        out[0] = baseAxis(eYaw, prevYaw, evYaw, p[0], p[1], p[2]);
        out[1] = baseAxis(ePitch, prevPitch, evPitch, p[3], p[4], p[5]);
    }

    public static String encodeBase(float[] p) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < p.length; i++) sb.append(i == 0 ? "" : ",").append(String.format(java.util.Locale.ROOT, "%.4f", p[i]));
        return sb.toString();
    }

    public static float[] decodeBase(String s) {
        float[] d = defaultBaseParams();
        if (s == null) return d;
        try {
            String[] q = s.split(",");
            if (q.length != d.length) return d;
            float[] r = new float[d.length];
            for (int i = 0; i < r.length; i++) r[i] = Mth.clamp(Float.parseFloat(q[i]), d[i] * 0.3F, d[i] * 3F);
            return r;
        } catch (NumberFormatException e) {
            return d;
        }
    }

    public static void baselineFromFeatures(float[] f, int off, float[] out) {
        baseline(f[off + F_ERR_YAW] * 180F, f[off + F_HIST_START] * 30F, f[off + F_EV_YAW] * 10F,
                f[off + F_ERR_PITCH] * 90F, f[off + F_HIST_START + 1] * 30F, f[off + F_EV_YAW + 1] * 10F, out);
    }

    private static final int[] MIRROR_NEG = {0, 2, 6, 9, 19, 23, 47, 49, 51, 53, 55, 57, 59, 61, 64, 66};

    public static void mirror(float[] f) {
        for (int k : MIRROR_NEG) f[k] = -f[k];
        float t = f[32];
        f[32] = f[33];
        f[33] = t;
    }

    public static final int F_ERR_YAW = 0;
    public static final int F_ERR_PITCH = 1;
    public static final int F_HIST_START = 46 + 1 + 0;
    public static final int F_EV_YAW = 66;

    private static final float[] histYaw = new float[HISTORY];
    private static final float[] histPitch = new float[HISTORY];
    private static float prevYaw, prevPitch;
    private static boolean hasPrev;

    private static int lastTargetId = Integer.MIN_VALUE;
    private static float prevErrYaw, prevErrPitch;
    private static boolean hasPrevErr;

    public static float errYaw, errPitch;
    public static float errVelYaw, errVelPitch;
    public static boolean errVelValid;

    private NeuralFeatures() {
    }

    public static void reset() {
        java.util.Arrays.fill(histYaw, 0F);
        java.util.Arrays.fill(histPitch, 0F);
        hasPrev = false;
        hasPrevErr = false;
        lastTargetId = Integer.MIN_VALUE;
    }

    public static void resetTarget() {
        hasPrevErr = false;
        lastTargetId = Integer.MIN_VALUE;
    }

    public static void tick() {
        if (mc.player == null) {
            reset();
            return;
        }
        float yaw = NeuralMc.yaw();
        float pitch = NeuralMc.pitch();
        if (hasPrev) {
            System.arraycopy(histYaw, 0, histYaw, 1, HISTORY - 1);
            System.arraycopy(histPitch, 0, histPitch, 1, HISTORY - 1);
            histYaw[0] = Mth.wrapDegrees(yaw - prevYaw);
            histPitch[0] = pitch - prevPitch;
        }
        prevYaw = yaw;
        prevPitch = pitch;
        hasPrev = true;
    }

    public static float lastYawDelta() {
        return histYaw[0];
    }

    public static float lastPitchDelta() {
        return histPitch[0];
    }

    public static float prevYawDelta() {
        return histYaw[1];
    }

    public static float prevPitchDelta() {
        return histPitch[1];
    }

    private static float clamp(float v, float lim) {
        if (Float.isNaN(v)) return 0F;
        return Mth.clamp(v, -lim, lim);
    }

    private static float b(boolean v) {
        return v ? 1F : 0F;
    }

    public static boolean build(LivingEntity target, float[] out) {
        return build(target, null, out);
    }

    public static float angleErrorTo(LivingEntity target) {
        if (mc.player == null || target == null) return 0F;
        AABB box = target.getBoundingBox();
        Vec3 center = new Vec3(target.getX(), box.minY + (box.maxY - box.minY) * 0.5, target.getZ());
        float[] a = angles(mc.player.getEyePosition(), center);
        return (float) Math.hypot(Mth.wrapDegrees(a[0] - NeuralMc.yaw()), a[1] - NeuralMc.pitch());
    }

    public static Vec3 pointAlong(float yaw, float pitch, double distance) {
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double cp = Math.cos(pr);
        return mc.player.getEyePosition().add(-Math.sin(yr) * cp * distance, -Math.sin(pr) * distance, Math.cos(yr) * cp * distance);
    }

    public static boolean build(LivingEntity target, Vec3 aimPoint, float[] out) {
        if (mc.player == null || mc.level == null || out.length < SIZE) return false;
        if (target == null && aimPoint == null) return false;
        final boolean virtual = target == null;

        Vec3 eye = mc.player.getEyePosition();
        Vec3 center;
        Vec3 nearest;
        if (aimPoint != null) {
            center = aimPoint;
            nearest = aimPoint;
        } else {
            AABB box = target.getBoundingBox();
            center = new Vec3(target.getX(), box.minY + (box.maxY - box.minY) * 0.5, target.getZ());
            nearest = NeuralMc.nearestPoint(target);
        }

        float pYaw = NeuralMc.yaw();
        float pPitch = NeuralMc.pitch();

        float[] cAngles = angles(eye, center);
        float[] nAngles = angles(eye, nearest);
        float eYaw = Mth.wrapDegrees(cAngles[0] - pYaw);
        float ePitch = cAngles[1] - pPitch;
        errYaw = eYaw;
        errPitch = ePitch;

        int id = virtual ? -1 : (aimPoint != null ? -target.getId() - 2 : target.getId());
        if (id != lastTargetId) {
            hasPrevErr = false;
            lastTargetId = id;
        }
        float errVelYaw = hasPrevErr ? Mth.wrapDegrees(eYaw - prevErrYaw) : 0F;
        float errVelPitch = hasPrevErr ? ePitch - prevErrPitch : 0F;
        NeuralFeatures.errVelYaw = errVelYaw;
        NeuralFeatures.errVelPitch = errVelPitch;
        errVelValid = hasPrevErr;
        prevErrYaw = eYaw;
        prevErrPitch = ePitch;
        hasPrevErr = true;

        double rad = Math.toRadians(pYaw);
        double sin = Math.sin(rad), cos = Math.cos(rad);

        Vec3 rel = center.subtract(eye);
        float relRight = (float) (-rel.x * cos - rel.z * sin);
        float relFwd = (float) (-rel.x * sin + rel.z * cos);

        Vec3 tv = virtual ? Vec3.ZERO : target.getDeltaMovement();
        float tvRight = (float) (-tv.x * cos - tv.z * sin);
        float tvFwd = (float) (-tv.x * sin + tv.z * cos);

        Vec3 pv = mc.player.getDeltaMovement();
        float pvRight = (float) (-pv.x * cos - pv.z * sin);
        float pvFwd = (float) (-pv.x * sin + pv.z * cos);

        int i = 0;
        out[i++] = clamp(eYaw / 180F, 1F);
        out[i++] = clamp(ePitch / 90F, 1F);
        out[i++] = clamp(Mth.wrapDegrees(nAngles[0] - pYaw) / 180F, 1F);
        out[i++] = clamp((nAngles[1] - pPitch) / 90F, 1F);
        out[i++] = clamp((float) (nearest.subtract(eye).length() / 6.0), 3F);
        out[i++] = clamp((float) ((virtual ? nearest.subtract(eye).length() : NeuralMc.strictDistance(target)) / 6.0), 3F);
        out[i++] = clamp(relRight / 6F, 3F);
        out[i++] = clamp(relFwd / 6F, 3F);
        out[i++] = clamp((float) rel.y / 3F, 3F);
        out[i++] = clamp(tvRight * 5F, 3F);
        out[i++] = clamp(tvFwd * 5F, 3F);
        out[i++] = clamp((float) tv.y * 5F, 3F);
        out[i++] = virtual ? 1F : b(target.onGround());
        out[i++] = virtual ? 0F : clamp(target.hurtTime / 10F, 1F);
        out[i++] = virtual ? 0.6F : clamp(target.getBbWidth(), 3F);
        out[i++] = virtual ? 1.8F : clamp(target.getBbHeight(), 4F);
        out[i++] = virtual ? 0F : b(target.isShiftKeyDown());
        out[i++] = virtual ? 0F : b(target.isSprinting());
        out[i++] = virtual ? 0F : b(target.isUsingItem() || target.isBlocking());
        out[i++] = virtual ? 0F : clamp(Mth.wrapDegrees(target.getYRot() - pYaw) / 180F, 1F);
        out[i++] = virtual ? 0F : clamp(target.getXRot() / 90F, 1F);
        out[i++] = virtual ? 0F : clamp(target.getArmorCoverPercentage(), 1F);
        out[i++] = virtual ? 1F : clamp(target.getHealth() / 20F, 3F);
        out[i++] = clamp(pvRight * 5F, 3F);
        out[i++] = clamp(pvFwd * 5F, 3F);
        out[i++] = clamp((float) pv.y * 5F, 3F);
        out[i++] = b(mc.player.onGround());
        out[i++] = b(mc.player.isSprinting());
        out[i++] = b(mc.player.isShiftKeyDown());
        out[i++] = clamp((float) mc.player.fallDistance / 5F, 3F);
        out[i++] = b(mc.options.keyUp.isDown());
        out[i++] = b(mc.options.keyDown.isDown());
        out[i++] = b(mc.options.keyLeft.isDown());
        out[i++] = b(mc.options.keyRight.isDown());
        out[i++] = b(mc.options.keyJump.isDown());
        out[i++] = b(mc.options.keyShift.isDown());
        out[i++] = clamp(mc.player.getAttackStrengthScale(0.5F), 1F);
        ItemStack held = mc.player.getMainHandItem();
        boolean sword = held.is(net.minecraft.tags.ItemTags.SWORDS);
        boolean axe = held.is(net.minecraft.tags.ItemTags.AXES);
        out[i++] = b(sword);
        out[i++] = b(axe);
        out[i++] = b(!sword && !axe && (held.is(Items.MACE) || held.is(Items.TRIDENT)));
        out[i++] = clamp(ping() / 200F, 3F);
        out[i++] = clamp(mc.getFps() / 240F, 3F);
        out[i++] = virtual ? 0F : b(NeuralMc.rayTraceEntity(pYaw, pPitch, 6.0, target));
        out[i++] = virtual ? 1F : b(mc.player.hasLineOfSight(target));
        out[i++] = clamp(mc.player.hurtTime / 10F, 1F);
        out[i++] = clamp(nearbyCount() / 5F, 3F);
        out[i++] = clamp(pPitch / 90F, 1F);
        for (int h = 0; h < HISTORY; h++) {
            out[i++] = clamp(histYaw[h] / 30F, 3F);
            out[i++] = clamp(histPitch[h] / 30F, 3F);
        }
        out[i++] = clamp((float) Math.hypot(histYaw[0], histPitch[0]) / 30F, 3F);
        out[i++] = clamp((histYaw[0] - histYaw[1]) / 30F, 3F);
        out[i++] = clamp((histPitch[0] - histPitch[1]) / 30F, 3F);
        out[i++] = clamp(errVelYaw / 10F, 3F);
        out[i++] = clamp(errVelPitch / 10F, 3F);

        if (i != SIZE) {
            throw new IllegalStateException("NeuralFeatures size mismatch: " + i + " != " + SIZE);
        }
        for (int k = 0; k < SIZE; k++) {
            if (Float.isNaN(out[k]) || Float.isInfinite(out[k])) return false;
        }
        return true;
    }

    private static float[] angles(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Mth.clamp(-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))), -90.0, 90.0);
        return new float[]{yaw, pitch};
    }

    private static int nearbyCount() {
        int n = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity le && le != mc.player && le.isAlive() && mc.player.distanceToSqr(le) < 36.0) n++;
        }
        return n;
    }

    private static float ping() {
        if (mc.getConnection() == null || mc.player == null) return 0F;
        var entry = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return entry == null ? 0F : entry.getLatency();
    }
}
