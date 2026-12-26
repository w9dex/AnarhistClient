package dev.features.characters;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class SpringBones {
    private static final float STEP = 1 / 120f;
    private static final int MAX_STEPS = 10;
    private static final float MODEL_Y = 1.501f;
    private static final float HIT_RADIUS = 0.012f;

    private final CharacterPack pack;
    private final CharacterPack.SpringBone[] bones;
    private final float[] length;
    private final float[] stiffness;
    private final float[] keep;
    private final float[] gravity;
    private final long[] colliderMask;
    private final List<Collider> colliders = new ArrayList<>();
    private final int[] hanging;

    private final float[][] tail, prev;
    private final Quaternionf[] swing;
    private final Matrix4f[] skin;

    private boolean fresh = true;
    private long lastNanos;
    private float accumulator;
    private double ox, oy, oz;
    private float yaw, scale = 1;

    private SpringBones(CharacterPack pack) {
        this.pack = pack;
        bones = pack.springs;
        int n = bones.length;
        length = new float[n];
        stiffness = new float[n];
        keep = new float[n];
        gravity = new float[n];
        colliderMask = new long[n];
        tail = new float[n][3];
        prev = new float[n][3];
        swing = new Quaternionf[n];
        skin = new Matrix4f[n];
        for (int b = 0; b < n; b++) {
            CharacterPack.SpringBone bone = bones[b];
            length[b] = dist(bone.head(), bone.tail());
            boolean hair = bone.part() == CharacterPack.HEAD;
            float drag = hair ? 0.4f : 0.5f;
            keep[b] = (float) Math.sqrt(1 - drag);
            stiffness[b] = hair ? 0.9f : 1.4f;
            gravity[b] = hair ? 0.25f : 0.3f;
            swing[b] = new Quaternionf();
            skin[b] = new Matrix4f();
        }
        buildColliders();
        for (int b = 0; b < n; b++) {
            float[] t = bones[b].tail();
            long mask = 0;
            for (int c = 0; c < colliders.size(); c++) {
                if (!colliders.get(c).contains(t[0], t[1], t[2], HIT_RADIUS)) mask |= 1L << c;
            }
            colliderMask[b] = mask;
        }
        int count = 0;
        float[] w = pack.springWeight;
        int vertices = pack.share.length;
        int[] list = new int[vertices];
        if (w != null) {
            for (int v = 0; v < vertices; v++) {
                if (w[v * 4] + w[v * 4 + 1] + w[v * 4 + 2] + w[v * 4 + 3] > 1e-3f) list[count++] = v;
            }
        }
        hanging = java.util.Arrays.copyOf(list, count);
    }

    static @Nullable SpringBones of(CharacterPack pack, int entity) {
        if (pack.springs.length == 0 || pack.springWeight == null) return null;
        if (pack.physics.size() > 24) pack.physics.clear();
        return pack.physics.computeIfAbsent(entity, id -> new SpringBones(pack));
    }

    private static final class Collider {
        final int part;
        final float[] a, b;
        final float radius;
        final Vector3f pa = new Vector3f(), pb = new Vector3f();

        Collider(int part, float[] a, float[] b, float radius) {
            this.part = part;
            this.a = a;
            this.b = b;
            this.radius = radius;
        }

        boolean contains(float x, float y, float z, float margin) {
            Vector3f c = closest(a[0], a[1], a[2], b[0], b[1], b[2], x, y, z, new Vector3f());
            float r = radius + margin;
            return sq(x - c.x) + sq(y - c.y) + sq(z - c.z) < r * r;
        }

        void pose(Matrix4f[] parts) {
            parts[part].transformPosition(a[0], a[1], a[2], pa);
            parts[part].transformPosition(b[0], b[1], b[2], pb);
        }

        boolean push(Vector3f q, Vector3f scratch) {
            closest(pa.x, pa.y, pa.z, pb.x, pb.y, pb.z, q.x, q.y, q.z, scratch);
            float dx = q.x - scratch.x, dy = q.y - scratch.y, dz = q.z - scratch.z;
            float r = radius + HIT_RADIUS;
            float d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= r * r) return false;
            float d = (float) Math.sqrt(d2);
            if (d < 1e-6f) {
                dz = 1;
                d = 1;
            }
            float k = r / d;
            q.set(scratch.x + dx * k, scratch.y + dy * k, scratch.z + dz * k);
            return true;
        }

        private static Vector3f closest(float ax, float ay, float az, float bx, float by, float bz, float x, float y, float z, Vector3f out) {
            float abx = bx - ax, aby = by - ay, abz = bz - az;
            float len2 = abx * abx + aby * aby + abz * abz;
            float t = len2 < 1e-10f ? 0 : Mth.clamp(((x - ax) * abx + (y - ay) * aby + (z - az) * abz) / len2, 0, 1);
            return out.set(ax + abx * t, ay + aby * t, az + abz * t);
        }
    }

    private void buildColliders() {
        float[] p = pack.positions;
        float[] sw = pack.springWeight;
        int n = pack.share.length;
        float neckY = pack.joints[CharacterPack.HEAD][1];
        float hipY = (pack.joints[CharacterPack.RIGHT_LEG][1] + pack.joints[CharacterPack.LEFT_LEG][1]) / 2;
        float[] head = bounds();
        float[] torso = bounds();
        for (int v = 0; v < n; v++) {
            if (sw != null && sw[v * 4] + sw[v * 4 + 1] + sw[v * 4 + 2] + sw[v * 4 + 3] > 0.05f) continue;
            int part = pack.share[v] >= 0.5f ? pack.partA[v] : pack.partB[v];
            float x = p[v * 3], y = p[v * 3 + 1], z = p[v * 3 + 2];
            if (part == CharacterPack.HEAD && y < neckY) grow(head, x, y, z);
            else if (part == CharacterPack.BODY && y > neckY + 0.08f && y < hipY) grow(torso, x, y, z);
        }
        if (head[0] <= head[3]) {
            float r = Math.min(head[3] - head[0], head[5] - head[2]) / 2 * 0.9f;
            float[] c = {(head[0] + head[3]) / 2, (head[1] + head[4]) / 2, (head[2] + head[5]) / 2};
            colliders.add(new Collider(CharacterPack.HEAD, c, c, r));
        }
        if (torso[0] <= torso[3]) {
            float cx = (torso[0] + torso[3]) / 2, cz = (torso[2] + torso[5]) / 2;
            float halfWidth = (torso[3] - torso[0]) / 2, r = (torso[5] - torso[2]) / 2 * 0.85f;
            float top = neckY + 0.08f + r * 0.5f, bottom = hipY;
            if (halfWidth * 0.85f > r * 1.2f) {
                float off = halfWidth * 0.85f - r;
                colliders.add(new Collider(CharacterPack.BODY, new float[]{cx - off, top, cz}, new float[]{cx - off, bottom, cz}, r));
                colliders.add(new Collider(CharacterPack.BODY, new float[]{cx + off, top, cz}, new float[]{cx + off, bottom, cz}, r));
            } else {
                colliders.add(new Collider(CharacterPack.BODY, new float[]{cx, top, cz}, new float[]{cx, bottom, cz}, r));
            }
        }
        limb(CharacterPack.RIGHT_ARM, CharacterPack.RIGHT_FOREARM);
        limb(CharacterPack.LEFT_ARM, CharacterPack.LEFT_FOREARM);
        limb(CharacterPack.RIGHT_LEG, CharacterPack.RIGHT_SHIN);
        limb(CharacterPack.LEFT_LEG, CharacterPack.LEFT_SHIN);
    }

    private void limb(int part, int lower) {
        float[] a = pack.joints[part], b = pack.joints[lower];
        if (dist(a, b) < 0.05f) return;
        float[] p = pack.positions;
        float[] sw = pack.springWeight;
        double sum = 0;
        int count = 0;
        for (int v = 0; v < pack.share.length; v++) {
            if (sw != null && sw[v * 4] + sw[v * 4 + 1] + sw[v * 4 + 2] + sw[v * 4 + 3] > 0.05f) continue;
            int d = pack.share[v] >= 0.5f ? pack.partA[v] : pack.partB[v];
            if (d != part) continue;
            Vector3f c = Collider.closest(a[0], a[1], a[2], b[0], b[1], b[2], p[v * 3], p[v * 3 + 1], p[v * 3 + 2], new Vector3f());
            sum += Math.sqrt(sq(p[v * 3] - c.x) + sq(p[v * 3 + 1] - c.y) + sq(p[v * 3 + 2] - c.z));
            count++;
        }
        if (count < 10) return;
        colliders.add(new Collider(part, a.clone(), b.clone(), (float) (sum / count) * 0.85f));
    }

    private static float[] bounds() {
        return new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    }

    private static void grow(float[] b, float x, float y, float z) {
        b[0] = Math.min(b[0], x);
        b[1] = Math.min(b[1], y);
        b[2] = Math.min(b[2], z);
        b[3] = Math.max(b[3], x);
        b[4] = Math.max(b[4], y);
        b[5] = Math.max(b[5], z);
    }

    void update(Matrix4f[] parts, @Nullable AvatarRenderState state) {
        for (Collider c : colliders) c.pose(parts);
        boolean world = state != null && Math.abs(state.bodyRot - 180 - state.yRot) > 1e-3f;
        if (world) {
            long now = System.nanoTime();
            float dt = lastNanos == 0 ? 0 : (now - lastNanos) / 1.0e9f;
            if (lastNanos == 0 || dt >= 0.0004f) {
                lastNanos = now;
                step(parts, state, dt);
            }
        }
        Vector3f head = new Vector3f();
        Vector3f dir = new Vector3f();
        for (int b = 0; b < bones.length; b++) pose(parts, b, head, dir, swing[b]);
    }

    private static final float MOVE_SHARE = 0.18f, TURN_SHARE = 0.35f;

    private void step(Matrix4f[] parts, AvatarRenderState state, float dt) {
        double nx = state.x, ny = state.y, nz = state.z;
        float newYaw = state.bodyRot;
        boolean teleported = fresh || dt > 0.5f || Math.abs(nx - ox) + Math.abs(ny - oy) + Math.abs(nz - oz) > 3;
        float mx = (float) (nx - ox), my = (float) (ny - oy), mz = (float) (nz - oz);
        float oldYaw = yaw;
        float turn = Mth.wrapDegrees(newYaw - oldYaw);
        ox = nx;
        oy = ny;
        oz = nz;
        yaw = newYaw;
        scale = state.scale <= 0 ? 1 : state.scale;
        Vector3f head = new Vector3f(), dir = new Vector3f();
        if (teleported) {
            fresh = false;
            accumulator = 0;
            for (int b = 0; b < bones.length; b++) {
                swing[b].identity();
                pose(parts, b, head, dir, swing[b]);
                tail[b][0] = prev[b][0] = head.x + dir.x * length[b];
                tail[b][1] = prev[b][1] = head.y + dir.y * length[b];
                tail[b][2] = prev[b][2] = head.z + dir.z * length[b];
            }
            return;
        }
        Vector3f w = new Vector3f();
        float partYaw = oldYaw + turn * TURN_SHARE;
        for (int b = 0; b < bones.length; b++) {
            for (float[] p : new float[][]{tail[b], prev[b]}) {
                toWorld(p[0], p[1], p[2], oldYaw, w);
                w.sub(mx * MOVE_SHARE, my * MOVE_SHARE, mz * MOVE_SHARE);
                toModel(w.x, w.y, w.z, partYaw, w);
                set(p, w);
            }
        }
        accumulator = Math.min(accumulator + Math.min(dt, 0.1f), STEP * MAX_STEPS);
        Vector3f q = new Vector3f(), scratch = new Vector3f(), from = new Vector3f();
        Quaternionf identity = new Quaternionf();
        while (accumulator >= STEP) {
            accumulator -= STEP;
            for (int b = 0; b < bones.length; b++) {
                pose(parts, b, head, dir, identity);
                float[] t = tail[b], o = prev[b];
                float k = keep[b], s = stiffness[b] * STEP;
                q.set(t[0] + (t[0] - o[0]) * k + dir.x * s,
                    t[1] + (t[1] - o[1]) * k + dir.y * s + gravity[b] * STEP,
                    t[2] + (t[2] - o[2]) * k + dir.z * s);
                o[0] = t[0];
                o[1] = t[1];
                o[2] = t[2];
                q.sub(head);
                normalizeOr(q, dir).mul(length[b]).add(head);
                long mask = colliderMask[b];
                if (mask != 0) {
                    boolean moved = false;
                    for (int c = 0; c < colliders.size(); c++) {
                        if ((mask & 1L << c) != 0) moved |= colliders.get(c).push(q, scratch);
                    }
                    if (moved) {
                        q.sub(head);
                        normalizeOr(q, dir).mul(length[b]).add(head);
                    }
                }
                set(t, q);
                q.sub(head);
                if (q.lengthSquared() > 1e-12f) {
                    from.set(dir);
                    swing[b].rotationTo(from, q.normalize());
                } else {
                    swing[b].identity();
                }
                pose(parts, b, head, dir, swing[b]);
            }
        }
    }

    private void pose(Matrix4f[] parts, int b, Vector3f head, Vector3f dir, Quaternionf turn) {
        CharacterPack.SpringBone bone = bones[b];
        Matrix4f parent = bone.parent() >= 0 ? skin[bone.parent()] : parts[bone.part()];
        float[] h = bone.head(), t = bone.tail();
        parent.transformPosition(h[0], h[1], h[2], head);
        parent.transformDirection(t[0] - h[0], t[1] - h[1], t[2] - h[2], dir);
        float l = dir.length();
        if (l > 1e-8f) dir.div(l);
        Matrix4f m = skin[b];
        m.translation(head).rotate(turn).translate(-head.x, -head.y, -head.z).mul(parent);
    }

    void deform(float[] positions, float[] normals, Matrix4f[] parts) {
        float[] p = pack.positions;
        float[] nr = pack.normals;
        byte[] index = pack.springIndex;
        float[] weight = pack.springWeight;
        if (index == null || weight == null) return;
        Vector3f a = new Vector3f(), r = new Vector3f();
        for (int v : hanging) {
            int v3 = v * 3;
            float x = p[v3], y = p[v3 + 1], z = p[v3 + 2];
            float dx = 0, dy = 0, dz = 0, ex = 0, ey = 0, ez = 0;
            for (int j = 0; j < 4; j++) {
                int b = index[v * 4 + j] & 0xFF;
                if (b == 0xFF) continue;
                float w = weight[v * 4 + j];
                if (w <= 0) continue;
                Matrix4f bone = skin[b];
                Matrix4f part = parts[bones[b].part()];
                bone.transformPosition(x, y, z, a);
                part.transformPosition(x, y, z, r);
                dx += w * (a.x - r.x);
                dy += w * (a.y - r.y);
                dz += w * (a.z - r.z);
                bone.transformDirection(nr[v3], nr[v3 + 1], nr[v3 + 2], a);
                part.transformDirection(nr[v3], nr[v3 + 1], nr[v3 + 2], r);
                ex += w * (a.x - r.x);
                ey += w * (a.y - r.y);
                ez += w * (a.z - r.z);
            }
            positions[v3] += dx;
            positions[v3 + 1] += dy;
            positions[v3 + 2] += dz;
            normals[v3] += ex;
            normals[v3 + 1] += ey;
            normals[v3 + 2] += ez;
        }
    }

    private void toWorld(float x, float y, float z, float yaw, Vector3f out) {
        float ax = -x * scale, ay = -(y - MODEL_Y) * scale, az = z * scale;
        float t = (180 - yaw) * Mth.DEG_TO_RAD;
        float c = Mth.cos(t), s = Mth.sin(t);
        out.set(ax * c + az * s, ay, -ax * s + az * c);
    }

    private void toModel(float x, float y, float z, float yaw, Vector3f out) {
        float t = (180 - yaw) * Mth.DEG_TO_RAD;
        float c = Mth.cos(t), s = Mth.sin(t);
        float ax = x * c - z * s, az = x * s + z * c;
        out.set(-ax / scale, MODEL_Y - y / scale, az / scale);
    }

    private static Vector3f normalizeOr(Vector3f v, Vector3f fallback) {
        float l = v.length();
        if (l > 1e-8f) return v.div(l);
        return v.set(fallback).normalize();
    }

    private static void set(float[] a, Vector3f v) {
        a[0] = v.x;
        a[1] = v.y;
        a[2] = v.z;
    }

    private static float dist(float[] a, float[] b) {
        return (float) Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2]));
    }

    private static float sq(float v) {
        return v * v;
    }
}
