package dev.features.characters;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

final class HairSway {
    private static final int SEGMENTS = 4;
    private static final int LEVELS = 40;
    private static final float RAMP = 0.22f;
    private static final float[] OMEGA = {7.5f, 6.5f, 5.5f, 4.8f};
    private static final float ZETA = 0.5f;
    private static final float MAX_BACK = 0.6f, MAX_FRONT = 0.35f, MAX_SIDE = 0.4f, MAX_BEND = 0.32f;
    private static final float MAX_ACCEL = 25;
    private static final float SINK = 0.015f;
    private static final float SIDE_BAND = 0.05f;
    private static final int MAX_SAMPLES = 120;

    private final CharacterPack pack;
    private final int[] vertex;
    private final float[] weight;
    private final float[] level;
    private final float[] front;
    private final float top, bottom;
    private final @Nullable ArmCollision outline;
    private final Chain[] chains = new Chain[2];

    private boolean fresh = true;
    private long lastNanos;
    private double ox, oy, oz;
    private double vx, vy, vz;
    private float yaw, yawSpeed;

    private final class Chain {
        final float[][] pivot = new float[SEGMENTS][];
        final float[] pitch = new float[SEGMENTS], pitchV = new float[SEGMENTS];
        final float[] roll = new float[SEGMENTS], rollV = new float[SEGMENTS];
        final Matrix4f[] levels = new Matrix4f[LEVELS];
        int[] sample = new int[0];
        float[] allowance = new float[0];
        float scale = 1;

        Chain() {
            for (int i = 0; i < LEVELS; i++) levels[i] = new Matrix4f();
        }

        void reset() {
            java.util.Arrays.fill(pitch, 0);
            java.util.Arrays.fill(pitchV, 0);
            java.util.Arrays.fill(roll, 0);
            java.util.Arrays.fill(rollV, 0);
            scale = 1;
        }
    }

    private HairSway(CharacterPack pack) {
        this.pack = pack;
        float neckY = pack.joints[CharacterPack.HEAD][1];
        float[] p = pack.positions;
        int n = pack.share.length;
        int[] list = new int[n];
        float[] ws = new float[n];
        int count = 0;
        float low = neckY;
        for (int v = 0; v < n; v++) {
            float below = p[v * 3 + 1] - neckY;
            if (below <= 0) continue;
            float onHead = 0;
            if (pack.partA[v] == CharacterPack.HEAD) onHead += pack.share[v];
            if (pack.partB[v] == CharacterPack.HEAD && pack.partA[v] != CharacterPack.HEAD) onHead += 1 - pack.share[v];
            if (onHead < 0.02f) continue;
            float t = Math.min(1, below / RAMP);
            list[count] = v;
            ws[count] = onHead * t * t * (3 - 2 * t);
            low = Math.max(low, p[v * 3 + 1]);
            count++;
        }
        vertex = java.util.Arrays.copyOf(list, count);
        weight = java.util.Arrays.copyOf(ws, count);
        top = neckY;
        bottom = Math.max(low, neckY + 0.05f);
        level = new float[count];
        for (int i = 0; i < count; i++) level[i] = Mth.clamp((p[vertex[i] * 3 + 1] - top) / (bottom - top) * (LEVELS - 1), 0, LEVELS - 1);

        ArmCollision arms = pack.arms != null ? pack.arms : ArmCollision.of(pack);
        outline = arms.usable ? arms : null;
        float split = outline != null ? outline.cz : pack.joints[CharacterPack.BODY][2];
        front = new float[count];
        for (int i = 0; i < count; i++) front[i] = smooth((split + SIDE_BAND - p[vertex[i] * 3 + 2]) / (2 * SIDE_BAND));

        float[] neck = pack.joints[CharacterPack.HEAD];
        for (int ci = 0; ci < 2; ci++) {
            Chain chain = chains[ci] = new Chain();
            boolean isFront = ci == 1;
            for (int k = 0; k < SEGMENTS; k++) {
                float y = top + (bottom - top) * k / SEGMENTS;
                float band = (bottom - top) / SEGMENTS * 0.5f;
                double sx = 0, sz = 0;
                int c = 0;
                for (int i = 0; i < count; i++) {
                    int v = vertex[i];
                    if ((front[i] > 0.5f) != isFront || Math.abs(p[v * 3 + 1] - y) > band) continue;
                    sx += p[v * 3];
                    sz += p[v * 3 + 2];
                    c++;
                }
                chain.pivot[k] = c > 0 ? new float[]{(float) (sx / c), y, (float) (sz / c)} : new float[]{neck[0], y, neck[2]};
            }
            if (outline == null) continue;
            int mine = 0;
            for (int i = 0; i < count; i++) if (weight[i] >= 0.3f && (front[i] > 0.5f) == isFront) mine++;
            int stride = Math.max(1, mine / MAX_SAMPLES);
            int[] picked = new int[Math.min(MAX_SAMPLES, mine)];
            float[] allow = new float[picked.length];
            int m = 0, seen = 0;
            for (int i = 0; i < count && m < picked.length; i++) {
                if (weight[i] < 0.3f || (front[i] > 0.5f) != isFront) continue;
                if (seen++ % stride != 0) continue;
                int v = vertex[i];
                float x = p[v * 3], y = p[v * 3 + 1], z = p[v * 3 + 2];
                picked[m] = v;
                allow[m] = Math.max(0, outline.outline(x, y, z) - radial(outline, x, z));
                m++;
            }
            chain.sample = java.util.Arrays.copyOf(picked, m);
            chain.allowance = java.util.Arrays.copyOf(allow, m);
        }
    }

    private static float radial(ArmCollision o, float x, float z) {
        float dx = x - o.cx, dz = z - o.cz;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static @Nullable HairSway of(CharacterPack pack, int entity) {
        if (pack.sway.size() > 24) pack.sway.clear();
        HairSway sway = pack.sway.computeIfAbsent(entity, id -> new HairSway(pack));
        return sway.vertex.length == 0 ? null : sway;
    }

    void apply(float[] positions, float[] normals, Matrix4f[] parts, float headYaw, @Nullable AvatarRenderState state) {
        if (state != null && Math.abs(state.bodyRot - 180 - state.yRot) > 1e-3f) step(state, parts, headYaw);
        for (Chain chain : chains) build(chain, parts, headYaw, chain.scale);

        Matrix4f head = parts[CharacterPack.HEAD];
        float[] p = pack.positions;
        float[] nr = pack.normals;
        Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f();
        for (int i = 0; i < vertex.length; i++) {
            int v3 = vertex[i] * 3;
            float w = weight[i];
            float lv = level[i];
            int j = Math.min((int) lv, LEVELS - 2);
            float t = lv - j;
            float f = front[i];
            pose(chains[0], j, t, p[v3], p[v3 + 1], p[v3 + 2], false, a, c);
            if (f > 0) {
                pose(chains[1], j, t, p[v3], p[v3 + 1], p[v3 + 2], false, d, c);
                a.lerp(d, f);
            }
            head.transformPosition(p[v3], p[v3 + 1], p[v3 + 2], b);
            positions[v3] += w * (a.x - b.x);
            positions[v3 + 1] += w * (a.y - b.y);
            positions[v3 + 2] += w * (a.z - b.z);
            pose(chains[0], j, t, nr[v3], nr[v3 + 1], nr[v3 + 2], true, a, c);
            if (f > 0) {
                pose(chains[1], j, t, nr[v3], nr[v3 + 1], nr[v3 + 2], true, d, c);
                a.lerp(d, f);
            }
            head.transformDirection(nr[v3], nr[v3 + 1], nr[v3 + 2], b);
            normals[v3] += w * (a.x - b.x);
            normals[v3 + 1] += w * (a.y - b.y);
            normals[v3 + 2] += w * (a.z - b.z);
        }
    }

    private static void pose(Chain chain, int j, float t, float x, float y, float z, boolean direction, Vector3f out, Vector3f scratch) {
        if (direction) {
            chain.levels[j].transformDirection(x, y, z, out);
            chain.levels[j + 1].transformDirection(x, y, z, scratch);
        } else {
            chain.levels[j].transformPosition(x, y, z, out);
            chain.levels[j + 1].transformPosition(x, y, z, scratch);
        }
        out.lerp(scratch, t);
    }

    private void build(Chain chain, Matrix4f[] parts, float headYaw, float s) {
        float[] neck = pack.joints[CharacterPack.HEAD];
        Vector3f at = parts[CharacterPack.HEAD].transformPosition(neck[0], neck[1], neck[2], new Vector3f());
        float segment = (bottom - top) / SEGMENTS;
        Matrix4f bend = new Matrix4f();
        for (int j = 0; j < LEVELS; j++) {
            float y = top + (bottom - top) * j / (LEVELS - 1);
            float yawHere = headYaw * (1 - 0.65f * smooth((y - top) / (bottom - top))) * s;
            bend.identity();
            for (int k = 0; k < SEGMENTS; k++) {
                float amount = smooth((y - chain.pivot[k][1]) / segment);
                if (amount <= 0) break;
                float relPitch = (chain.pitch[k] - (k > 0 ? chain.pitch[k - 1] : 0)) * s * amount;
                float relRoll = (chain.roll[k] - (k > 0 ? chain.roll[k - 1] : 0)) * s * amount;
                float[] q = chain.pivot[k];
                bend.translate(q[0], q[1], q[2]).rotateX(relPitch).rotateZ(relRoll).translate(-q[0], -q[1], -q[2]);
            }
            chain.levels[j].translation(at).rotateY(yawHere).translate(-neck[0], -neck[1], -neck[2]).mul(bend);
        }
    }

    private boolean sinks(Chain chain, Matrix4f[] parts) {
        if (outline == null || chain.sample.length == 0) return false;
        Matrix4f toBody = parts[CharacterPack.BODY].invert(new Matrix4f());
        float[] p = pack.positions;
        float span = bottom - top;
        Vector3f a = new Vector3f(), c = new Vector3f();
        for (int i = 0; i < chain.sample.length; i++) {
            int v = chain.sample[i];
            float lv = Mth.clamp((p[v * 3 + 1] - top) / span * (LEVELS - 1), 0, LEVELS - 1);
            int j = Math.min((int) lv, LEVELS - 2);
            pose(chain, j, lv - j, p[v * 3], p[v * 3 + 1], p[v * 3 + 2], false, a, c);
            toBody.transformPosition(a);
            float need = outline.outline(a.x, a.y, a.z);
            if (need <= 0) continue;
            if (radial(outline, a.x, a.z) < need - chain.allowance[i] - SINK) return true;
        }
        return false;
    }

    private void step(AvatarRenderState state, Matrix4f[] parts, float headYaw) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : (now - lastNanos) / 1.0e9f;
        if (lastNanos != 0 && dt < 0.0004f) return;
        lastNanos = now;
        double nx = state.x, ny = state.y, nz = state.z;
        if (fresh || dt > 0.5f || Math.abs(nx - ox) + Math.abs(ny - oy) + Math.abs(nz - oz) > 3) {
            fresh = false;
            ox = nx;
            oy = ny;
            oz = nz;
            yaw = state.bodyRot;
            vx = vy = vz = 0;
            yawSpeed = 0;
            for (Chain chain : chains) chain.reset();
            return;
        }
        dt = Math.min(dt, 0.1f);
        double k = Math.min(1, dt * 10);
        double nvx = vx + ((nx - ox) / dt - vx) * k, nvy = vy + ((ny - oy) / dt - vy) * k, nvz = vz + ((nz - oz) / dt - vz) * k;
        double ax = Mth.clamp((nvx - vx) / dt, -MAX_ACCEL, MAX_ACCEL);
        double ay = Mth.clamp((nvy - vy) / dt, -MAX_ACCEL, MAX_ACCEL);
        double az = Mth.clamp((nvz - vz) / dt, -MAX_ACCEL, MAX_ACCEL);
        vx = nvx;
        vy = nvy;
        vz = nvz;
        ox = nx;
        oy = ny;
        oz = nz;
        float turn = Mth.wrapDegrees(state.bodyRot - yaw) / dt;
        yaw = state.bodyRot;
        yawSpeed += (Mth.clamp(turn, -900, 900) - yawSpeed) * Math.min(1, dt * 10);

        float r = yaw * Mth.DEG_TO_RAD;
        float sin = Mth.sin(r), cos = Mth.cos(r);
        double speedAhead = -vx * sin + vz * cos;
        double accelAhead = -ax * sin + az * cos;
        double accelRight = -ax * cos - az * sin;
        float targetPitch = (float) (accelAhead * 0.03 + Mth.clamp(speedAhead, 0, 8) * 0.028 + Math.max(0, ay) * 0.01 - Math.min(0, vy) * 0.015);
        float targetRoll = (float) (-yawSpeed * 0.001 - accelRight * 0.025);
        targetPitch = Mth.clamp(targetPitch, -MAX_FRONT, MAX_BACK);
        targetRoll = Mth.clamp(targetRoll, -MAX_SIDE, MAX_SIDE);

        int steps = Math.max(1, (int) Math.ceil(dt / (1 / 240f)));
        float h = dt / steps;
        for (Chain chain : chains) {
            for (int i = 0; i < steps; i++) {
                for (int s = 0; s < SEGMENTS; s++) {
                    float w = OMEGA[s];
                    float tp = s == 0 ? targetPitch : chain.pitch[s - 1] + targetPitch * 0.15f;
                    float tr = s == 0 ? targetRoll : chain.roll[s - 1] + targetRoll * 0.15f;
                    chain.pitchV[s] += (w * w * (tp - chain.pitch[s]) - 2 * ZETA * w * chain.pitchV[s]) * h;
                    chain.rollV[s] += (w * w * (tr - chain.roll[s]) - 2 * ZETA * w * chain.rollV[s]) * h;
                    chain.pitch[s] += chain.pitchV[s] * h;
                    chain.roll[s] += chain.rollV[s] * h;
                }
            }
            for (int s = 0; s < SEGMENTS; s++) {
                float pp = s > 0 ? chain.pitch[s - 1] : 0, pr = s > 0 ? chain.roll[s - 1] : 0;
                float cp = Mth.clamp(Mth.clamp(chain.pitch[s], pp - MAX_BEND, pp + MAX_BEND), -MAX_FRONT, MAX_BACK);
                float cr = Mth.clamp(Mth.clamp(chain.roll[s], pr - MAX_BEND, pr + MAX_BEND), -MAX_SIDE, MAX_SIDE);
                if (cp != chain.pitch[s]) chain.pitchV[s] = 0;
                if (cr != chain.roll[s]) chain.rollV[s] = 0;
                chain.pitch[s] = cp;
                chain.roll[s] = cr;
            }
            collide(chain, parts, headYaw);
        }
    }

    private void collide(Chain chain, Matrix4f[] parts, float headYaw) {
        chain.scale = 1;
        build(chain, parts, headYaw, 1);
        if (!sinks(chain, parts)) return;
        float lo = 0, hi = 1;
        for (int i = 0; i < 7; i++) {
            float mid = (lo + hi) / 2;
            build(chain, parts, headYaw, mid);
            if (sinks(chain, parts)) hi = mid;
            else lo = mid;
        }
        for (int s = 0; s < SEGMENTS; s++) {
            chain.pitch[s] *= lo;
            chain.roll[s] *= lo;
            chain.pitchV[s] *= lo * 0.3f;
            chain.rollV[s] *= lo * 0.3f;
        }
        build(chain, parts, headYaw, 1);
        if (!sinks(chain, parts)) return;
        lo = 0;
        hi = 1;
        for (int i = 0; i < 7; i++) {
            float mid = (lo + hi) / 2;
            build(chain, parts, headYaw, mid);
            if (sinks(chain, parts)) hi = mid;
            else lo = mid;
        }
        chain.scale = lo;
    }
}
