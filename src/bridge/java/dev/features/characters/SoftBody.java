package dev.features.characters;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class SoftBody {
    private static final float CHEST_OMEGA = 10.5f, CHEST_ZETA = 0.2f, CHEST_REACH = 0.3f;
    private static final float HIPS_OMEGA = 12.5f, HIPS_ZETA = 0.28f, HIPS_REACH = 0.22f;
    private static final float MIN_BULGE = 0.018f;
    private static final float GAIN = 0.4f;
    private static final float MAX_ACCEL = 40;
    private static final float STEP_BOB = 0.05f;
    private static final float WALK_FREQUENCY = 0.6662f;
    private static final float SUBSTEP = 1 / 240f;

    private final CharacterPack pack;
    private final List<Region> regions = new ArrayList<>();

    private boolean fresh = true;
    private long lastNanos;
    private double ox, oy, oz;
    private double vx, vy, vz;

    private static final class Region {
        final int[] vertex;
        final float[] weight;
        final float omega, zeta, reach;
        final Vector3f offset = new Vector3f();
        final Vector3f velocity = new Vector3f();

        Region(int[] vertex, float[] weight, float omega, float zeta, float reach) {
            this.vertex = vertex;
            this.weight = weight;
            this.omega = omega;
            this.zeta = zeta;
            this.reach = reach;
        }
    }

    private SoftBody(CharacterPack pack) {
        this.pack = pack;
        float top = pack.joints[CharacterPack.BODY][1];
        float hips = (pack.joints[CharacterPack.RIGHT_LEG][1] + pack.joints[CharacterPack.LEFT_LEG][1]) / 2;
        float length = hips - top;
        if (length < 0.2f) return;
        boolean[] torso = torsoVertices();
        for (int side = -1; side <= 1; side += 2) {
            float tune = 1 + side * 0.05f;
            addRegion(torso, side, top + 0.15f * length, top + 0.55f * length, top + 0.62f * length, top + 0.8f * length, true,
                CHEST_OMEGA * tune, CHEST_ZETA, CHEST_REACH);
            addRegion(torso, side, hips - 0.2f * length, hips + 0.25f * length, top + 0.45f * length, top + 0.62f * length, false,
                HIPS_OMEGA * tune, HIPS_ZETA, HIPS_REACH);
        }
    }

    private boolean[] torsoVertices() {
        int n = pack.share.length;
        boolean[] torso = new boolean[n];
        for (int v = 0; v < n; v++) torso[v] = isTorsoPart(pack.partA[v]) && isTorsoPart(pack.partB[v]) && !onSpring(v);
        return torso;
    }

    private static boolean isTorsoPart(int part) {
        return part == CharacterPack.BODY || part == CharacterPack.RIGHT_LEG || part == CharacterPack.LEFT_LEG;
    }

    private boolean onSpring(int v) {
        if (pack.springWeight == null) return false;
        float sum = 0;
        for (int k = 0; k < 4; k++) sum += pack.springWeight[v * 4 + k];
        return sum > 0.05f;
    }

    private void addRegion(boolean[] torso, int side, float bandTop, float bandBottom, float baseTop, float baseBottom, boolean front,
                           float omega, float zeta, float reach) {
        float[] p = pack.positions;
        float cx = pack.joints[CharacterPack.BODY][0];
        float facing = front ? -1 : 1;
        int tip = -1;
        float tipDepth = -Float.MAX_VALUE;
        float baseDepth = -Float.MAX_VALUE;
        for (int v = 0; v < torso.length; v++) {
            if (!torso[v]) continue;
            float x = (p[v * 3] - cx) * side, y = p[v * 3 + 1], depth = p[v * 3 + 2] * facing;
            if (x < 0.015f || x > 0.3f) continue;
            if (y >= bandTop && y <= bandBottom && depth > tipDepth) {
                tipDepth = depth;
                tip = v;
            }
            if (y >= baseTop && y <= baseBottom) baseDepth = Math.max(baseDepth, depth);
        }
        float bulge = tipDepth - baseDepth;
        if (tip < 0 || bulge < MIN_BULGE) return;
        float radius = Mth.clamp(bulge * 2.2f, 0.06f, 0.16f);
        float tx = p[tip * 3], ty = p[tip * 3 + 1], tz = p[tip * 3 + 2];
        int[] list = new int[torso.length];
        float[] weights = new float[torso.length];
        int count = 0;
        for (int v = 0; v < torso.length; v++) {
            if (!torso[v]) continue;
            float dx = p[v * 3] - tx, dy = p[v * 3 + 1] - ty, dz = p[v * 3 + 2] - tz;
            float falloff = 1 - (float) Math.sqrt(dx * dx + dy * dy + dz * dz) / radius;
            float sideBlend = smooth(((p[v * 3] - cx) * side + 0.01f) / 0.03f);
            float w = smooth(falloff) * sideBlend;
            if (w <= 0.01f) continue;
            list[count] = v;
            weights[count] = w;
            count++;
        }
        regions.add(new Region(Arrays.copyOf(list, count), Arrays.copyOf(weights, count), omega, zeta, radius * reach));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static @Nullable SoftBody of(CharacterPack pack, int entity) {
        if (pack.soft.size() > 24) pack.soft.clear();
        SoftBody body = pack.soft.computeIfAbsent(entity, id -> new SoftBody(pack));
        return body.regions.isEmpty() ? null : body;
    }

    void apply(float[] positions, Matrix4f[] parts, @Nullable AvatarRenderState state) {
        if (state != null && Math.abs(state.bodyRot - 180 - state.yRot) > 1e-3f) step(state, parts[CharacterPack.BODY]);
        Matrix4f body = parts[CharacterPack.BODY];
        Vector3f moved = new Vector3f();
        for (Region region : regions) {
            body.transformDirection(region.offset, moved);
            for (int i = 0; i < region.vertex.length; i++) {
                int v3 = region.vertex[i] * 3;
                float w = region.weight[i];
                positions[v3] += moved.x * w;
                positions[v3 + 1] += moved.y * w;
                positions[v3 + 2] += moved.z * w;
            }
        }
    }

    private void step(AvatarRenderState state, Matrix4f body) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : (now - lastNanos) / 1.0e9f;
        if (lastNanos != 0 && dt < 0.0004f) return;
        lastNanos = now;
        double nx = state.x, nz = state.z;
        double ny = state.y - Math.abs(Mth.sin(state.walkAnimationPos * WALK_FREQUENCY)) * Math.min(1, state.walkAnimationSpeed) * STEP_BOB;
        if (fresh || dt > 0.5f || Math.abs(nx - ox) + Math.abs(ny - oy) + Math.abs(nz - oz) > 3) {
            fresh = false;
            ox = nx;
            oy = ny;
            oz = nz;
            vx = vy = vz = 0;
            for (Region region : regions) {
                region.offset.zero();
                region.velocity.zero();
            }
            return;
        }
        dt = Math.min(dt, 0.1f);
        double nvx = (nx - ox) / dt, nvy = (ny - oy) / dt, nvz = (nz - oz) / dt;
        float ax = (float) Mth.clamp((nvx - vx) / dt, -MAX_ACCEL, MAX_ACCEL);
        float ay = (float) Mth.clamp((nvy - vy) / dt, -MAX_ACCEL, MAX_ACCEL);
        float az = (float) Mth.clamp((nvz - vz) / dt, -MAX_ACCEL, MAX_ACCEL);
        vx = nvx;
        vy = nvy;
        vz = nvz;
        ox = nx;
        oy = ny;
        oz = nz;

        float yaw = state.bodyRot * Mth.DEG_TO_RAD;
        float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        Vector3f push = new Vector3f(ax * cos + az * sin, -ay, ax * sin - az * cos);
        body.invert(new Matrix4f()).transformDirection(push).mul(-GAIN);

        int steps = Math.max(1, (int) Math.ceil(dt / SUBSTEP));
        float h = dt / steps;
        for (Region region : regions) {
            float w = region.omega;
            Vector3f o = region.offset, vel = region.velocity;
            for (int i = 0; i < steps; i++) {
                vel.x += (push.x - w * w * o.x - 2 * region.zeta * w * vel.x) * h;
                vel.y += (push.y - w * w * o.y - 2 * region.zeta * w * vel.y) * h;
                vel.z += (push.z - w * w * o.z - 2 * region.zeta * w * vel.z) * h;
                o.fma(h, vel);
            }
            float length = o.length();
            if (length > region.reach) {
                o.mul(region.reach / length);
                vel.mul(0.5f);
            }
        }
    }
}
