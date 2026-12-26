package dev.features.characters;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class ArmCollision {
    private static final int NY = 48, NA = 36;
    private static final float MAX_LIFT = 0.6f;
    private static final float SINK = 0.25f;

    final float cx, cz, y0, y1;
    private final float[] radius;
    private final float[][] arm = new float[2][];
    private final float[] armRadius = new float[2];
    final boolean usable;

    private ArmCollision(CharacterPack pack) {
        float[] p = pack.positions;
        int n = pack.share.length;
        float shoulderY = Math.min(pack.joints[CharacterPack.RIGHT_ARM][1], pack.joints[CharacterPack.LEFT_ARM][1]);
        float kneeY = Math.min(pack.joints[CharacterPack.RIGHT_SHIN][1], pack.joints[CharacterPack.LEFT_SHIN][1]);
        boolean[] in = new boolean[n];
        double sx = 0, sz = 0;
        int count = 0;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int v = 0; v < n; v++) {
            if (isArm(pack.partA[v]) || isArm(pack.partB[v]) && pack.share[v] < 0.98f) continue;
            int part = pack.share[v] >= 0.5f ? pack.partA[v] : pack.partB[v];
            float y = p[v * 3 + 1];
            if (y < shoulderY) continue;
            boolean thigh = (part == CharacterPack.RIGHT_LEG || part == CharacterPack.LEFT_LEG) && y < kneeY;
            if (part != CharacterPack.BODY && !thigh) continue;
            in[v] = true;
            sx += p[v * 3];
            sz += p[v * 3 + 2];
            count++;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        usable = count > 50 && hi - lo > 0.2f;
        cx = count > 0 ? (float) (sx / count) : 0;
        cz = count > 0 ? (float) (sz / count) : 0;
        y0 = lo;
        y1 = hi;
        radius = new float[NY * NA];
        if (usable) {
            for (int v = 0; v < n; v++) {
                if (!in[v]) continue;
                float x = p[v * 3] - cx, y = p[v * 3 + 1], z = p[v * 3 + 2] - cz;
                int yi = Mth.clamp((int) ((y - y0) / (y1 - y0) * NY), 0, NY - 1);
                int ai = angleBin(x, z);
                float r = (float) Math.sqrt(x * x + z * z);
                radius[yi * NA + ai] = Math.max(radius[yi * NA + ai], r);
            }
            for (int pass = 0; pass < 3; pass++) {
                float[] copy = radius.clone();
                for (int yi = 0; yi < NY; yi++) {
                    for (int ai = 0; ai < NA; ai++) {
                        if (copy[yi * NA + ai] > 0) continue;
                        float m = Math.max(copy[yi * NA + (ai + 1) % NA], copy[yi * NA + (ai + NA - 1) % NA]);
                        if (yi > 0) m = Math.max(m, copy[(yi - 1) * NA + ai]);
                        if (yi < NY - 1) m = Math.max(m, copy[(yi + 1) * NA + ai]);
                        radius[yi * NA + ai] = m;
                    }
                }
            }
        }
        for (int s = 0; s < 2; s++) {
            int upper = s == 0 ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM;
            int lower = s == 0 ? CharacterPack.RIGHT_FOREARM : CharacterPack.LEFT_FOREARM;
            float[] sh = pack.joints[upper], el = pack.joints[lower];
            float[] hand;
            CharacterPack.Attachment a = pack.attachments.get(s == 0 ? "right_hand" : "left_hand");
            if (a != null) hand = new float[]{sh[0] + a.ox() / 16, sh[1] + a.oy() / 16 - 1 / 16f, sh[2] + a.oz() / 16};
            else hand = new float[]{el[0] + (el[0] - sh[0]) * 0.9f, el[1] + (el[1] - sh[1]) * 0.9f, el[2] + (el[2] - sh[2]) * 0.9f};
            arm[s] = new float[]{sh[0], sh[1], sh[2], el[0], el[1], el[2], hand[0], hand[1], hand[2]};
            double sum = 0;
            int c = 0;
            Vector3f q = new Vector3f();
            for (int v = 0; v < n; v++) {
                int part = pack.share[v] >= 0.5f ? pack.partA[v] : pack.partB[v];
                if (part != upper && part != lower) continue;
                float x = p[v * 3], y = p[v * 3 + 1], z = p[v * 3 + 2];
                float d1 = segment(sh, el, x, y, z, q), d2 = segment(el, hand, x, y, z, q);
                sum += Math.min(d1, d2);
                c++;
            }
            armRadius[s] = Mth.clamp(c > 0 ? (float) (sum / c) * 0.7f : 0.03f, 0.015f, 0.06f);
        }
    }

    private static boolean isArm(int part) {
        return part == CharacterPack.RIGHT_ARM || part == CharacterPack.LEFT_ARM || part == CharacterPack.RIGHT_FOREARM
            || part == CharacterPack.LEFT_FOREARM;
    }

    private static int angleBin(float x, float z) {
        float a = (float) Math.atan2(z, x) / Mth.TWO_PI;
        if (a < 0) a += 1;
        return Mth.clamp((int) (a * NA), 0, NA - 1);
    }

    private static float segment(float[] a, float[] b, float x, float y, float z, Vector3f out) {
        float abx = b[0] - a[0], aby = b[1] - a[1], abz = b[2] - a[2];
        float len2 = abx * abx + aby * aby + abz * abz;
        float t = len2 < 1e-10f ? 0 : Mth.clamp(((x - a[0]) * abx + (y - a[1]) * aby + (z - a[2]) * abz) / len2, 0, 1);
        out.set(a[0] + abx * t, a[1] + aby * t, a[2] + abz * t);
        return (float) Math.sqrt((x - out.x) * (x - out.x) + (y - out.y) * (y - out.y) + (z - out.z) * (z - out.z));
    }

    static ArmCollision build(CharacterPack pack) {
        return new ArmCollision(pack);
    }

    static ArmCollision of(CharacterPack pack) {
        if (pack.arms == null) pack.arms = new ArmCollision(pack);
        return pack.arms;
    }

    float outline(float x, float y, float z) {
        if (y < y0 || y > y1) return 0;
        float fy = Mth.clamp((y - y0) / (y1 - y0) * NY - 0.5f, 0, NY - 1);
        int yi = Math.min((int) fy, NY - 2);
        float ty = fy - yi;
        float a = (float) Math.atan2(z - cz, x - cx) / Mth.TWO_PI;
        if (a < 0) a += 1;
        float fa = a * NA - 0.5f;
        if (fa < 0) fa += NA;
        int ai = (int) fa % NA, aj = (ai + 1) % NA;
        float ta = fa - (int) fa;
        float r0 = radius[yi * NA + ai] * (1 - ta) + radius[yi * NA + aj] * ta;
        float r1 = radius[(yi + 1) * NA + ai] * (1 - ta) + radius[(yi + 1) * NA + aj] * ta;
        return r0 * (1 - ty) + r1 * ty;
    }

    static void apply(HumanoidModel<?> model, CharacterPack pack, boolean rightFree, boolean leftFree, float[] lift, float dt) {
        ArmCollision c = of(pack);
        if (!c.usable) return;
        Matrix4f body = CharacterRender.skin(pack, model.body, CharacterPack.BODY);
        Matrix4f toBody = body.invert(new Matrix4f());
        for (int s = 0; s < 2; s++) {
            ModelPart part = s == 0 ? model.rightArm : model.leftArm;
            float elbow = s == 0 ? CharacterAnimator.elbowRight : CharacterAnimator.elbowLeft;
            float sign = s == 0 ? 1 : -1;
            float base = part.zRot;
            float want = 0;
            float speed = 14;
            if (s == 0 ? rightFree : leftFree) {
                if (c.sinks(pack, part, s, elbow, toBody)) {
                    part.zRot = base + sign * MAX_LIFT;
                    if (c.sinks(pack, part, s, elbow, toBody)) {
                        speed = 3;
                    } else {
                        float lo = 0, hi = MAX_LIFT;
                        for (int i = 0; i < 10; i++) {
                            float mid = (lo + hi) / 2;
                            part.zRot = base + sign * mid;
                            if (c.sinks(pack, part, s, elbow, toBody)) lo = mid;
                            else hi = mid;
                        }
                        want = hi;
                    }
                }
            }
            if (dt > 0) lift[s] += (want - lift[s]) * (1 - (float) Math.exp(-speed * dt));
            part.zRot = base + sign * lift[s];
        }
    }

    private boolean sinks(CharacterPack pack, ModelPart part, int side, float elbow, Matrix4f toBody) {
        int upperIndex = side == 0 ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM;
        int lowerIndex = side == 0 ? CharacterPack.RIGHT_FOREARM : CharacterPack.LEFT_FOREARM;
        Matrix4f upper = CharacterRender.skin(pack, part, upperIndex);
        Matrix4f lower = CharacterRender.bend(upper, pack.joints[lowerIndex], -elbow);
        float[] a = arm[side];
        Vector3f q = new Vector3f();
        float[] ts = {0.5f, 0.75f, 1f, 1.33f, 1.66f, 2f};
        for (float t : ts) {
            Matrix4f m;
            float x, y, z;
            if (t <= 1) {
                m = upper;
                x = a[0] + (a[3] - a[0]) * t;
                y = a[1] + (a[4] - a[1]) * t;
                z = a[2] + (a[5] - a[2]) * t;
            } else {
                m = lower;
                float u = t - 1;
                x = a[3] + (a[6] - a[3]) * u;
                y = a[4] + (a[7] - a[4]) * u;
                z = a[5] + (a[8] - a[5]) * u;
            }
            m.transformPosition(x, y, z, q);
            toBody.transformPosition(q);
            float need = outline(q.x, q.y, q.z);
            if (need <= 0) continue;
            float dx = q.x - cx, dz = q.z - cz;
            float r = need + armRadius[side] * SINK;
            if (dx * dx + dz * dz < r * r) return true;
        }
        return false;
    }
}
