package dev.features.characters.style;

import dev.features.characters.CharacterPack;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The gear a styled character wears over its clothes, built from its own mesh so it fits every body: corsets,
 * boots, gloves and harness straps are shells of the body (its triangles in that region, pushed out along the
 * normals and cut cleanly at the edges), chokers, belts, cuffs and bracelets are bands fitted to the cross section
 * of the mesh in 32 directions, and the hardware (O-rings, buckles, studs, spikes, chains, pendants, stilettos) sits
 * on them. Every vertex follows the parts of the nearest vertex of the body, so the gear moves with it.
 * <p>
 * The gear only ever covers: it is laid over what the character wears and never takes anything away.
 * <p>
 * Model space as in {@link CharacterPack}: Y down, the feet at 1.5, the front towards -Z, the left side on +X.
 */
public final class Gear {
    /** The rows of the gear atlas ({@link GearAtlas}), each the full width of the texture. */
    public static final int ROW_CORSET = 0, ROW_BOOT = 1, ROW_GLOVE = 2, ROW_STRAP = 3, ROW_BAND = 4, ROW_METAL = 5, ROW_GEM = 6, ROW_TRIM = 7;
    public static final int ROWS = 8;

    private static final float PX = 1 / 16f;

    /** The mesh, laid out like the one of a pack, and the triangles that hang on one arm (right, left). */
    public final float[] positions, normals, uvs;
    public final byte[] partA, partB;
    public final float[] share;
    public final int[] indices;
    public final int[][] armIndices = new int[2][];
    /** The feet lifted onto heels, or null: the positions of the pack to draw instead of its own. */
    public final float @org.jspecify.annotations.Nullable [] liftedBody;

    private Gear(Builder b, float @org.jspecify.annotations.Nullable [] liftedBody) {
        positions = b.pos.toArray();
        normals = b.nrm.toArray();
        uvs = b.uv.toArray();
        partA = b.pa.toArray();
        partB = b.pb.toArray();
        share = b.sh.toArray();
        indices = b.idx.toArray();
        this.liftedBody = liftedBody;
        armIndices[0] = arm(CharacterPack.RIGHT_ARM, CharacterPack.RIGHT_FOREARM);
        armIndices[1] = arm(CharacterPack.LEFT_ARM, CharacterPack.LEFT_FOREARM);
    }

    public int vertexCount() {
        return share.length;
    }

    private int[] arm(int arm, int forearm) {
        int[] out = new int[indices.length];
        int size = 0;
        for (int t = 0; t + 2 < indices.length; t += 3) {
            boolean all = true;
            for (int k = 0; k < 3 && all; k++) {
                int v = indices[t + k];
                all = (partA[v] == arm || partA[v] == forearm) && share[v] >= 0.5f;
            }
            if (all) {
                out[size++] = indices[t];
                out[size++] = indices[t + 1];
                out[size++] = indices[t + 2];
            }
        }
        return Arrays.copyOf(out, size);
    }

    // ------------------------------------------------------------------------------------------------------------

    /** Builds the gear of a style for a pack. Off the render thread. */
    public static Gear build(CharacterPack pack, CharacterStyle style) {
        Body body = new Body(pack);
        Builder b = new Builder(pack, body);
        float[] lifted = null;

        // the corset first, the straps lie over it, the belts over both
        if (style.corset != CharacterStyle.Corset.NONE) corset(b, body, style);
        if (style.harness != CharacterStyle.Harness.NONE) harness(b, body, style);
        for (int i = 0; i < style.belts; i++) belt(b, body, style, i);
        if (style.boots != CharacterStyle.Boots.NONE) {
            for (int side = 0; side < 2; side++) boot(b, body, style, side);
            if (style.heels) lifted = heels(b, body, pack);
        }
        if (style.gloves != CharacterStyle.Gloves.NONE) for (int side = 0; side < 2; side++) glove(b, body, style, side);
        for (int side = 0; side < 2; side++) for (int i = 0; i < style.bracelets; i++) bracelet(b, body, style, side, i);
        choker(b, body, style);
        for (int i = 0; i < style.chains; i++) chain(b, body, i);
        return new Gear(b, lifted);
    }

    /**
     * Whether the proportions could be those of a young character: the head (crown to chin) is large for the whole
     * height. Grown anime characters are around seven heads tall, young ones five to six. Packs are all scaled to
     * the player's height, so only the ratio says anything. Errs on the side of caution.
     */
    /**
     * Above this head to height ratio a character counts as possibly young. Measured on the demo set: grown designs
     * sit around 0.11 to 0.15, young looking ones from about 0.155 up, but hair and hats overlap the two, so the
     * line is drawn on the cautious side.
     */
    public static final float YOUNG_RATIO = 0.150f;

    public static boolean youthful(CharacterPack pack) {
        return headRatio(pack) > YOUNG_RATIO;
    }

    /** The height of the head (crown to chin) over the whole height, 1 when it cannot be measured. */
    public static float headRatio(CharacterPack pack) {
        Body body = new Body(pack);
        float top = Float.MAX_VALUE, feet = -Float.MAX_VALUE;
        for (int v = 0; v < body.n; v++) {
            float y = pack.positions[v * 3 + 1];
            feet = Math.max(feet, y);
            // the crown: the top of the head itself, not hair ornaments or ears sticking up (no swinging vertices)
            if (pack.partA[v] == CharacterPack.HEAD && !body.swinging[v]) top = Math.min(top, y);
        }
        float chin = body.chinY();
        if (top == Float.MAX_VALUE || feet <= top) return 1;
        // hair piled on top makes the head look taller than it is, so the line is drawn low (see YOUNG_RATIO)
        return (chin - top) / (feet - top);
    }

    // the pieces ---------------------------------------------------------------------------------------------------

    private static void corset(Builder b, Body body, CharacterStyle style) {
        float torso = body.hipY - body.shoulderY;
        float bottom = body.hipY - torso * 0.02f;
        float top = body.hipY - torso * switch (style.corset) {
            case CINCHER -> 0.36f;
            case UNDERBUST -> 0.52f;
            default -> 0.58f;
        };
        boolean[] region = body.torsoRegion();
        // the shell, between the two heights, cut straight
        b.shell(region, 0.22f * PX, ROW_CORSET, v -> body.angleU(v), v -> (v.y - top) / (bottom - top),
            v -> v.y - top, v -> bottom - v.y);
        // piping along both edges
        b.ring(body.regionSection(region, top), top, 0.4f * PX, 0.22f * PX, ROW_TRIM, 0.25f * PX, body.torsoParts);
        b.ring(body.regionSection(region, bottom), bottom, 0.4f * PX, 0.22f * PX, ROW_TRIM, 0.25f * PX, body.torsoParts);
    }

    private static void harness(Builder b, Body body, CharacterStyle style) {
        float torso = body.hipY - body.shoulderY;
        float low = body.hipY - torso * 0.05f;
        float high = body.shoulderY - torso * 0.25f; // over the shoulders
        float half = 0.55f * PX;
        boolean[] region = body.torsoRegion();
        float[] centers = switch (style.harness) {
            case SUSPENDERS, BELTS -> new float[] {-0.42f, 0.42f, (float) Math.PI - 0.42f, (float) Math.PI + 0.42f};
            default -> new float[] {-0.42f, 0.42f};
        };
        for (float c : centers) strap(b, body, region, c, 0, low, high, half);
        if (style.harness == CharacterStyle.Harness.CROSS) {
            // an X over the back, crossing between the shoulder blades
            float mid = body.hipY - torso * 0.55f;
            float slope = 1.6f / torso;
            strap(b, body, region, (float) Math.PI, slope, low, high, half);
            strap(b, body, region, (float) Math.PI, -slope, low, high, half);
            float[] cross = body.surfacePoint((float) Math.PI, mid, 1.4f * PX);
            b.torus(cross, body.outward((float) Math.PI), 0.75f * PX, 0.22f * PX, body.torsoParts);
        } else if (style.harness == CharacterStyle.Harness.BELTS) {
            // a band under the chest, all the way round, with rings where the straps cross it
            float y = body.hipY - torso * 0.55f;
            b.shell(region, 0.45f * PX, ROW_STRAP, v -> body.angleU(v), v -> (v.y - (y - half)) / (2 * half),
                v -> v.y - (y - half), v -> (y + half) - v.y);
            for (float c : centers) {
                float[] p = body.surfacePoint(c, y, 1.6f * PX);
                b.torus(p, body.outward(c), 0.6f * PX, 0.2f * PX, body.torsoParts);
            }
        }
        // buckles where the straps meet the waist
        for (float c : centers) {
            float[] p = body.surfacePoint(c, low - 0.6f * PX, 1.5f * PX);
            b.buckle(p, body.outward(c), new float[] {0, 1, 0}, 1.0f * PX, 0.8f * PX, body.torsoParts);
        }
    }

    /** A strap on the torso: around {@code center} (radians from the front), leaning by {@code slope} per unit up. */
    private static void strap(Builder b, Body body, boolean[] region, float center, float slope, float low, float high, float half) {
        float mid = (low + high) / 2;
        b.shell(region, 0.38f * PX, ROW_STRAP,
            v -> (v.y - high) / (low - high) * 3,
            v -> 0.5f + body.arcDistance(v, center + slope * (v.y - mid)) / (2 * half),
            v -> half - Math.abs(body.arcDistance(v, center + slope * (v.y - mid))),
            v -> low - v.y, v -> v.y - high);
    }

    private static void belt(Builder b, Body body, CharacterStyle style, int index) {
        // the first belt on the natural waist, the others below it towards the hips
        float waist = body.waistY();
        float y = waist + index * 1.15f * PX;
        float[] fit = body.regionSection(body.torsoRegion(), y);
        // a skirt flaring out there would turn the belt into a hoop: then no belt
        if (median(fit) > median(body.regionSection(body.torsoRegion(), waist)) * 1.3f + 0.3f * PX) return;
        // the second and the third belt hang low on one side
        float tilt = index == 0 ? 0 : (index == 1 ? 0.16f : -0.12f);
        float height = (index == 0 ? 1.0f : 0.8f) * PX;
        // fitted to the body, not to a skirt flaring around it
        float[] radius = body.regionSection(body.torsoRegion(), y);
        int ring = b.ringTilted(radius, y, tilt, height, 0.35f * PX, ROW_BAND, 0.4f * PX + index * 0.3f * PX, body.hipParts);
        // a buckle on the front, studs all round if the style likes them
        float angle = index == 0 ? 0 : (index == 1 ? -0.5f : 0.6f);
        float[] p = b.ringPoint(ring, angle, 0.3f * PX);
        b.buckle(p, body.outward(angle), new float[] {(float) Math.sin(tilt) * 0, 1, 0}, 1.5f * PX, 1.2f * PX, body.hipParts);
        if (style.spikes) {
            for (int i = 0; i < 18; i++) {
                float a = (float) (i * Math.PI * 2 / 18) + 0.17f;
                if (Math.abs(BodyMath.wrap(a - angle)) < 0.35f) continue;
                b.stud(b.ringPoint(ring, a, 0.2f * PX), body.outward(a), 0.32f * PX, body.hipParts);
            }
        }
    }

    private static void boot(Builder b, Body body, CharacterStyle style, int side) {
        Limb leg = body.leg(side);
        float cut = switch (style.boots) {
            case THIGH -> 0.32f;
            case KNEE -> 0.9f;
            default -> 1.7f;
        };
        b.shell(leg.region, 0.2f * PX, ROW_BOOT, v -> leg.angleU(v), v -> Math.min(1, (leg.param(v) - cut) / (2 - cut)),
            v -> leg.param(v) - cut);
        // a cuff at the top
        float[] c = leg.point(cut);
        b.limbRing(leg, cut, 0.55f * PX, 0.22f * PX, ROW_TRIM, 0.22f * PX);
        if (style.spikes && style.boots != CharacterStyle.Boots.ANKLE) {
            // a strap with studs around the ankle
            b.limbRing(leg, 1.78f, 0.5f * PX, 0.25f * PX, ROW_BAND, 0.3f * PX);
        }
    }

    /** Lifts the heels (the foot rocks onto its ball) and puts a stiletto under each. Returns the new positions. */
    private static float[] heels(Builder b, Body body, CharacterPack pack) {
        float[] p = pack.positions.clone();
        float lift = 0.9f * PX;
        for (int side = 0; side < 2; side++) {
            Limb leg = body.leg(side);
            Body.Foot foot = body.foot(leg);
            if (foot == null) continue;
            for (int v = 0; v < pack.share.length; v++) {
                if (!leg.region[v] && !leg.member(v)) continue;
                float y = p[v * 3 + 1], z = p[v * 3 + 2];
                if (y < foot.ankleY) continue;
                float behind = (z - foot.ballZ) / Math.max(1e-4f, foot.heelZ - foot.ballZ);
                if (behind <= 0) continue;
                float low = Math.min(1, (y - foot.ankleY) / Math.max(1e-4f, foot.soleY - foot.ankleY));
                p[v * 3 + 1] -= lift * Math.min(1, behind) * (0.35f + 0.65f * low);
            }
            // the stiletto: from under the lifted heel down to the ground, thinning
            float[] top = {foot.x, foot.soleY - lift * 0.95f, foot.heelZ - 0.55f * PX};
            float[] bottom = {foot.x, foot.soleY, foot.heelZ - 0.35f * PX};
            b.taper(top, bottom, 0.42f * PX, 0.14f * PX, ROW_BOOT, leg.parts());
        }
        return p;
    }

    private static void glove(Builder b, Body body, CharacterStyle style, int side) {
        Limb arm = body.arm(side);
        float cut = switch (style.gloves) {
            case OPERA -> 0.42f;
            case ELBOW -> 0.98f;
            default -> 1.72f;
        };
        b.shell(arm.region, 0.16f * PX, ROW_GLOVE, v -> arm.angleU(v), v -> Math.min(1, (arm.param(v) - cut) / (2 - cut)),
            v -> arm.param(v) - cut);
        b.limbRing(arm, cut, 0.4f * PX, 0.18f * PX, ROW_TRIM, 0.18f * PX);
    }

    private static void bracelet(Builder b, Body body, CharacterStyle style, int side, int index) {
        Limb arm = body.arm(side);
        float at = 1.8f - index * 0.065f;
        int ring = b.limbRing(arm, at, 0.32f * PX, 0.2f * PX, index == 1 ? ROW_BAND : ROW_METAL, 0.3f * PX + index * 0.05f * PX);
        if (style.spikes && index == 0) {
            for (int i = 0; i < 8; i++) {
                float a = (float) (i * Math.PI / 4);
                float[] pos = b.ringPoint(ring, a, 0.25f * PX);
                b.spike(pos, b.ringNormal(ring, a), 0.9f * PX, 0.28f * PX, arm.parts());
            }
        }
    }

    private static void choker(Builder b, Body body, CharacterStyle style) {
        float y = body.neckY();
        // never over the face: the band with its height has to sit below the chin
        if (y - 0.6f * PX < body.chinY()) return;
        float[] radius = body.neckSection(y);
        // a plain profile wears a thin chain with the pendant instead of a collar
        boolean thin = style.choker == CharacterStyle.Choker.CHAIN || style.choker == CharacterStyle.Choker.NONE;
        int ring = b.ringTilted(radius, y, 0, (thin ? 0.4f : 0.85f) * PX, 0.3f * PX, thin ? ROW_METAL : ROW_BAND, 0.25f * PX, body.neckParts);
        float[] front = b.ringPoint(ring, 0, 0.2f * PX);
        float[] out = body.outward(0);
        switch (style.choker) {
            case O_RING -> {
                float[] c = {front[0], front[1] + 0.9f * PX, front[2] - 0.15f * PX};
                b.torus(c, out, 0.75f * PX, 0.2f * PX, body.neckParts);
            }
            case SPIKED -> {
                for (int i = -5; i <= 5; i++) {
                    float a = i * 0.28f;
                    b.spike(b.ringPoint(ring, a, 0.2f * PX), body.outward(a), 1.1f * PX, 0.3f * PX, body.neckParts);
                }
            }
            case CHAIN -> {
                for (int i = 0; i < 3; i++) {
                    float[] from = b.ringPoint(ring, -0.9f, 0.2f * PX), to = b.ringPoint(ring, 0.9f, 0.2f * PX);
                    b.chainLinks(from, to, (1.5f + i * 1.3f) * PX, 10 + i * 3, 0.35f * PX, body.neckParts);
                }
            }
            default -> {
            }
        }
        if (style.pendant) {
            float[] c = {front[0], front[1] + 1.1f * PX, front[2] - 0.2f * PX};
            b.torus(c, out, 0.4f * PX, 0.13f * PX, body.neckParts);
            float[] gem = {c[0], c[1] + 1.1f * PX, c[2] - 0.15f * PX};
            b.gem(gem, 0.55f * PX, 0.9f * PX, body.neckParts);
        }
    }

    private static void chain(Builder b, Body body, int index) {
        float y = body.waistY() + 0.8f * PX;
        if (median(body.regionSection(body.torsoRegion(), y)) > median(body.regionSection(body.torsoRegion(), body.waistY())) * 1.3f + 0.3f * PX) return;
        float[] radius = body.regionSection(body.torsoRegion(), y);
        // from the front of the hip round to the side (and on the other side for the second chain), drooping
        float from = index == 1 ? 0.5f : -0.5f, to = index == 1 ? 1.65f : -1.65f;
        if (index == 2) {
            from = -0.25f;
            to = 0.25f;
        }
        float[] p0 = body.ringPointOn(radius, y, from, 1.3f * PX);
        float[] p1 = body.ringPointOn(radius, y, to, 1.3f * PX);
        b.chainLinks(p0, p1, (index == 2 ? 3.2f : 2.2f) * PX, index == 2 ? 14 : 16, 0.42f * PX, body.hipParts);
    }

    static float median(float[] values) {
        float[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    // ------------------------------------------------------------------------------------------------------------

    /** Small angle helpers. */
    static final class BodyMath {
        static float wrap(float a) {
            float twoPi = (float) (Math.PI * 2);
            a %= twoPi;
            if (a > Math.PI) a -= twoPi;
            if (a < -Math.PI) a += twoPi;
            return a;
        }
    }

    /** A function of a vertex position (rest pose). */
    interface Field {
        float at(Vector3f v);
    }

    /** What the gear needs to know about the body: heights, axes, which vertices belong to what. */
    static final class Body {
        final CharacterPack pack;
        final int n;
        final float hipY, shoulderY, neckJointY;
        final float cx, cz;
        /** vertices that swing on spring bones of the head (hair) or are the head: never fitted against */
        final boolean[] hairOrHead;
        /** vertices that swing at all (hair, skirts, ribbons): no shells on them */
        final boolean[] swinging;
        final int[] torsoParts = {CharacterPack.BODY};
        final int[] hipParts = {CharacterPack.BODY};
        final int[] neckParts = {CharacterPack.HEAD, CharacterPack.BODY};
        private boolean[] torso;

        Body(CharacterPack pack) {
            this.pack = pack;
            n = pack.share.length;
            float[][] j = pack.joints;
            hipY = (j[CharacterPack.RIGHT_LEG][1] + j[CharacterPack.LEFT_LEG][1]) / 2;
            shoulderY = (j[CharacterPack.RIGHT_ARM][1] + j[CharacterPack.LEFT_ARM][1]) / 2;
            neckJointY = j[CharacterPack.HEAD][1];
            hairOrHead = new boolean[n];
            swinging = new boolean[n];
            for (int v = 0; v < n; v++) {
                hairOrHead[v] = pack.partA[v] == CharacterPack.HEAD && pack.share[v] > 0.4f;
                if (pack.springIndex != null && pack.springWeight != null) {
                    float w = 0;
                    boolean headBone = false;
                    for (int k = 0; k < 4; k++) {
                        int bone = pack.springIndex[v * 4 + k] & 0xFF;
                        if (bone == 0xFF) continue;
                        w += pack.springWeight[v * 4 + k];
                        if (rootPart(bone) == CharacterPack.HEAD) headBone = true;
                    }
                    if (w > 0.2f) {
                        swinging[v] = true;
                        if (headBone) hairOrHead[v] = true;
                    }
                }
            }
            // the axis of the torso: the middle of the body vertices around the waist
            double sx = 0, sz = 0;
            int count = 0;
            float waist = hipY - (hipY - shoulderY) * 0.3f;
            for (int v = 0; v < n; v++) {
                if (!isTorso(v)) continue;
                float y = pack.positions[v * 3 + 1];
                if (Math.abs(y - waist) > (hipY - shoulderY) * 0.2f) continue;
                sx += pack.positions[v * 3];
                sz += pack.positions[v * 3 + 2];
                count++;
            }
            cx = count > 0 ? (float) (sx / count) : j[CharacterPack.BODY][0];
            cz = count > 0 ? (float) (sz / count) : j[CharacterPack.BODY][2];
        }

        private int rootPart(int bone) {
            CharacterPack.SpringBone[] springs = pack.springs;
            int b = bone;
            for (int guard = 0; guard < 300 && springs[b].parent() >= 0; guard++) b = springs[b].parent();
            return springs[b].part();
        }

        boolean isTorso(int v) {
            return pack.partA[v] == CharacterPack.BODY && pack.share[v] > 0.5f && !hairOrHead[v];
        }

        /** The torso vertices a shell may use: no swinging cloth, nothing far out from the body (coat tails). */
        boolean[] torsoRegion() {
            if (torso != null) return torso;
            boolean[] keep = new boolean[n];
            float[] dist = new float[n];
            float[] s = new float[n];
            for (int v = 0; v < n; v++) {
                if (!isTorso(v) || swinging[v]) continue;
                keep[v] = true;
                dist[v] = (float) Math.hypot(pack.positions[v * 3] - cx, pack.positions[v * 3 + 2] - cz);
                s[v] = (pack.positions[v * 3 + 1] - shoulderY) / Math.max(1e-3f, hipY - shoulderY);
            }
            torso = radialFilter(keep, s, dist, -0.6f, 1.4f, false);
            return torso;
        }

        float angle(float x, float z) {
            return (float) Math.atan2(x - cx, -(z - cz));
        }

        float angleU(Vector3f v) {
            return (float) (angle(v.x, v.z) / (Math.PI * 2));
        }

        float arcDistance(Vector3f v, float center) {
            float r = (float) Math.hypot(v.x - cx, v.z - cz);
            return BodyMath.wrap(angle(v.x, v.z) - center) * Math.max(r, 2 * PX);
        }

        /** The direction straight out from the torso axis at an angle (0 the front). */
        float[] outward(float angle) {
            return new float[] {(float) Math.sin(angle), 0, -(float) Math.cos(angle)};
        }

        /**
         * The radius of the torso at a height in 32 directions: the outermost surface (over everything worn,
         * swinging cloth included but never the hair), or the innermost one.
         */
        float[] torsoSection(float y, boolean outer) {
            float band = 0.5f * PX;
            float[] r = new float[32];
            Arrays.fill(r, outer ? 0 : Float.MAX_VALUE);
            for (int v = 0; v < n; v++) {
                if (hairOrHead[v]) continue;
                int part = pack.partA[v];
                if (part != CharacterPack.BODY && !(part >= CharacterPack.RIGHT_LEG && part <= CharacterPack.LEFT_LEG && pack.positions[v * 3 + 1] < hipY + 1.5f * PX)) continue;
                float py = pack.positions[v * 3 + 1];
                if (Math.abs(py - y) > band) continue;
                float x = pack.positions[v * 3], z = pack.positions[v * 3 + 2];
                float d = (float) Math.hypot(x - cx, z - cz);
                if (d > 6 * PX) continue;
                int bin = bin(angle(x, z));
                r[bin] = outer ? Math.max(r[bin], d) : Math.min(r[bin], d);
            }
            return smooth(r, outer ? 0 : Float.MAX_VALUE, 3 * PX);
        }

        /**
         * The bottom of the chin: the lowest vertex of the face (the head alone, not swinging, in front of the head
         * joint and near the middle). Nothing of the gear may go above it.
         */
        float chinY() {
            float hx = pack.joints[CharacterPack.HEAD][0], hz = pack.joints[CharacterPack.HEAD][2];
            float chin = neckJointY;
            for (int v = 0; v < n; v++) {
                if (swinging[v] || pack.partA[v] != CharacterPack.HEAD || pack.share[v] < 0.97f) continue;
                float x = pack.positions[v * 3], y = pack.positions[v * 3 + 1], z = pack.positions[v * 3 + 2];
                if (z > hz || Math.abs(x - hx) > 1.2f * PX || y > shoulderY) continue;
                chin = Math.max(chin, y);
            }
            return Math.min(chin, shoulderY - 1.0f * PX);
        }

        /** The natural waist: the narrowest height of the torso between the hips and a little under the chest. */
        float waistY() {
            float torso = hipY - shoulderY;
            float best = hipY - torso * 0.2f, bestR = Float.MAX_VALUE;
            for (int i = 0; i <= 12; i++) {
                float y = hipY - torso * (0.05f + 0.4f * i / 12f);
                float r = median(regionSection(torsoRegion(), y));
                if (r > 0.2f * PX && r < bestR) {
                    bestR = r;
                    best = y;
                }
            }
            return best;
        }

        /** The outer radius of the vertices of a region around the torso axis at a height (32 directions). */
        float[] regionSection(boolean[] region, float y) {
            float band = 0.6f * PX;
            float[] r = new float[32];
            for (int v = 0; v < n; v++) {
                if (!region[v]) continue;
                float py = pack.positions[v * 3 + 1];
                if (Math.abs(py - y) > band) continue;
                float x = pack.positions[v * 3], z = pack.positions[v * 3 + 2];
                int bin = bin(angle(x, z));
                r[bin] = Math.max(r[bin], (float) Math.hypot(x - cx, z - cz));
            }
            return smooth(r, 0, 3 * PX);
        }

        /** The narrowest height of the neck, between the chin and the shoulders. */
        float neckY() {
            float chin = chinY();
            float from = chin + (shoulderY - chin) * 0.2f, to = shoulderY - (shoulderY - chin) * 0.25f;
            float best = (from + to) / 2;
            float bestR = Float.MAX_VALUE;
            for (int i = 0; i <= 10; i++) {
                float y = from + (to - from) * i / 10f;
                float[] r = neckSection(y);
                float mean = 0;
                for (float v : r) mean += v;
                mean /= r.length;
                if (mean < bestR - 1e-4f) {
                    bestR = mean;
                    best = y;
                }
            }
            return best;
        }

        /** The neck at a height: the innermost surface, so long hair and collars around it do not count. */
        float[] neckSection(float y) {
            float band = 0.45f * PX;
            float[] r = new float[32];
            Arrays.fill(r, Float.MAX_VALUE);
            float hx = pack.joints[CharacterPack.HEAD][0], hz = pack.joints[CharacterPack.HEAD][2];
            for (int v = 0; v < n; v++) {
                if (swinging[v]) continue;
                int part = pack.partA[v];
                if (part != CharacterPack.HEAD && part != CharacterPack.BODY) continue;
                if (part == CharacterPack.HEAD && pack.share[v] > 0.97f) continue;
                float py = pack.positions[v * 3 + 1];
                if (Math.abs(py - y) > band) continue;
                float x = pack.positions[v * 3], z = pack.positions[v * 3 + 2];
                float d = (float) Math.hypot(x - hx, z - hz);
                if (d < 0.4f * PX || d > 3 * PX) continue;
                int bin = bin((float) Math.atan2(x - hx, -(z - hz)));
                r[bin] = Math.min(r[bin], d);
            }
            return smooth(r, Float.MAX_VALUE, 1.1f * PX);
        }

        /** A point on the outer surface of the torso at an angle and a height, {@code out} further out. */
        float[] surfacePoint(float angle, float y, float out) {
            return ringPointOn(torsoSection(y, true), y, angle, out);
        }

        float[] ringPointOn(float[] radius, float y, float angle, float out) {
            float r = sample(radius, angle) + out;
            return new float[] {cx + (float) Math.sin(angle) * r, y, cz - (float) Math.cos(angle) * r};
        }

        Limb leg(int side) {
            int upper = side == 0 ? CharacterPack.RIGHT_LEG : CharacterPack.LEFT_LEG;
            int lower = side == 0 ? CharacterPack.RIGHT_SHIN : CharacterPack.LEFT_SHIN;
            return new Limb(this, upper, lower, true);
        }

        Limb arm(int side) {
            int upper = side == 0 ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM;
            int lower = side == 0 ? CharacterPack.RIGHT_FOREARM : CharacterPack.LEFT_FOREARM;
            return new Limb(this, upper, lower, false);
        }

        /** Where the foot is: the sole, the ankle, the ball and the heel along Z. */
        record Foot(float x, float soleY, float ankleY, float ballZ, float heelZ) {
        }

        Foot foot(Limb leg) {
            float sole = -Float.MAX_VALUE;
            for (int v = 0; v < n; v++) if (leg.member(v)) sole = Math.max(sole, pack.positions[v * 3 + 1]);
            if (sole == -Float.MAX_VALUE) return null;
            float ankle = sole - 1.6f * PX;
            float toe = Float.MAX_VALUE, heel = -Float.MAX_VALUE, sx = 0;
            int count = 0;
            for (int v = 0; v < n; v++) {
                if (!leg.member(v)) continue;
                float y = pack.positions[v * 3 + 1];
                if (y < sole - 0.8f * PX) continue;
                float z = pack.positions[v * 3 + 2];
                toe = Math.min(toe, z);
                heel = Math.max(heel, z);
                sx += pack.positions[v * 3];
                count++;
            }
            if (count == 0 || heel - toe < 0.5f * PX) return null;
            return new Foot(sx / count, sole, ankle, toe + (heel - toe) * 0.4f, heel);
        }

        static int bin(float angle) {
            int b = Math.round((float) (angle / (Math.PI * 2) * 32));
            return Math.floorMod(b, 32);
        }

        static float sample(float[] r, float angle) {
            float f = (float) (angle / (Math.PI * 2) * r.length);
            int i = (int) Math.floor(f);
            float t = f - i;
            return r[Math.floorMod(i, r.length)] * (1 - t) + r[Math.floorMod(i + 1, r.length)] * t;
        }

        /** Fills the directions nothing was found in from their neighbours, then smooths the ring twice. */
        static float[] smooth(float[] r, float empty, float fallback) {
            int len = r.length;
            boolean any = false;
            for (float v : r) any |= v != empty;
            if (!any) {
                Arrays.fill(r, fallback);
                return r;
            }
            float[] filled = r.clone();
            for (int i = 0; i < len; i++) {
                if (r[i] != empty) continue;
                int a = 1, b = 1;
                while (r[Math.floorMod(i - a, len)] == empty) a++;
                while (r[Math.floorMod(i + b, len)] == empty) b++;
                float ra = r[Math.floorMod(i - a, len)], rb = r[Math.floorMod(i + b, len)];
                filled[i] = ra + (rb - ra) * a / (float) (a + b);
            }
            for (int pass = 0; pass < 2; pass++) {
                float[] next = new float[len];
                for (int i = 0; i < len; i++) {
                    next[i] = 0.25f * filled[Math.floorMod(i - 1, len)] + 0.5f * filled[i] + 0.25f * filled[(i + 1) % len];
                }
                filled = next;
            }
            return filled;
        }

        /**
         * Keeps the vertices of a region that hug the limb or the torso: per slice along it, nothing much further out
         * than the body itself (40th percentile of the distances), so a wide skirt or coat is left alone.
         */
        boolean[] radialFilter(boolean[] keep, float[] s, float[] dist, float from, float to, boolean freeEnd) {
            return radialFilter(keep, s, dist, from, to, freeEnd, 1.7f);
        }

        boolean[] radialFilter(boolean[] keep, float[] s, float[] dist, float from, float to, boolean freeEnd, float spread) {
            int bins = 24;
            List<List<Float>> slices = new ArrayList<>();
            for (int i = 0; i < bins; i++) slices.add(new ArrayList<>());
            for (int v = 0; v < n; v++) {
                if (!keep[v]) continue;
                int bin = Math.max(0, Math.min(bins - 1, (int) ((s[v] - from) / (to - from) * bins)));
                slices.get(bin).add(dist[v]);
            }
            float[] limit = new float[bins];
            for (int i = 0; i < bins; i++) {
                List<Float> list = slices.get(i);
                if (list.isEmpty()) {
                    limit[i] = Float.MAX_VALUE;
                    continue;
                }
                float[] values = new float[list.size()];
                for (int k = 0; k < values.length; k++) values[k] = list.get(k);
                Arrays.sort(values);
                limit[i] = values[(int) (values.length * 0.4f)] * spread + 0.6f * PX;
            }
            boolean[] out = new boolean[n];
            for (int v = 0; v < n; v++) {
                if (!keep[v]) continue;
                // the hand and the foot reach far from the axis of the limb, they stay
                if (freeEnd && s[v] > 1.8f) {
                    out[v] = true;
                    continue;
                }
                int bin = Math.max(0, Math.min(bins - 1, (int) ((s[v] - from) / (to - from) * bins)));
                out[v] = dist[v] <= limit[bin];
            }
            return out;
        }
    }

    /** An arm or a leg as a bent line: from the root joint (0) to the elbow or knee (1) to the hand or foot (2). */
    static final class Limb {
        final Body body;
        final int upper, lower;
        final boolean leg;
        final float[] root, joint, end;
        final boolean[] region;

        Limb(Body body, int upper, int lower, boolean leg) {
            this.body = body;
            this.upper = upper;
            this.lower = lower;
            this.leg = leg;
            CharacterPack pack = body.pack;
            root = pack.joints[upper].clone();
            joint = pack.joints[lower].clone();
            // the end: the lower limb vertex farthest from the joint
            float best = -1;
            float[] far = {joint[0], joint[1] + (leg ? 6 : 5) * PX, joint[2]};
            for (int v = 0; v < body.n; v++) {
                if (pack.partA[v] != lower || pack.share[v] < 0.5f || body.swinging[v]) continue;
                float dx = pack.positions[v * 3] - joint[0], dy = pack.positions[v * 3 + 1] - joint[1], dz = pack.positions[v * 3 + 2] - joint[2];
                float d = dx * dx + dy * dy + dz * dz;
                if (d > best) {
                    best = d;
                    far = new float[] {pack.positions[v * 3], pack.positions[v * 3 + 1], pack.positions[v * 3 + 2]};
                }
            }
            if (leg) far[2] = joint[2]; // the toes reach forward, the axis goes down to the ankle
            end = far;
            boolean[] keep = new boolean[body.n];
            float[] s = new float[body.n];
            float[] dist = new float[body.n];
            Vector3f p = new Vector3f();
            for (int v = 0; v < body.n; v++) {
                if (!member(v) || body.swinging[v] || body.hairOrHead[v]) continue;
                keep[v] = true;
                p.set(pack.positions[v * 3], pack.positions[v * 3 + 1], pack.positions[v * 3 + 2]);
                s[v] = param(p);
                dist[v] = distance(p);
            }
            // arms hug tighter: a glove goes on the arm under a puffed sleeve, not over it
            region = body.radialFilter(keep, s, dist, 0, 2, true, leg ? 1.7f : 1.3f);
        }

        boolean member(int v) {
            CharacterPack pack = body.pack;
            int a = pack.partA[v];
            return (a == upper || a == lower) && pack.share[v] > 0.5f;
        }

        int[] parts() {
            return new int[] {upper, lower};
        }

        /** Where along the limb a point is: 0 at the root joint, 1 at the elbow or knee, 2 at the end. */
        float param(Vector3f v) {
            float t1 = project(root, joint, v), t2 = project(joint, end, v);
            float d1 = segDistance(root, joint, v, t1), d2 = segDistance(joint, end, v, t2);
            return d1 <= d2 ? Math.max(-0.5f, Math.min(1, t1)) : 1 + Math.max(0, Math.min(1.3f, t2));
        }

        float distance(Vector3f v) {
            float t1 = Math.max(0, Math.min(1, project(root, joint, v))), t2 = Math.max(0, Math.min(1, project(joint, end, v)));
            return Math.min(segDistance(root, joint, v, t1), segDistance(joint, end, v, t2));
        }

        float[] point(float s) {
            float[] a = s <= 1 ? root : joint, b = s <= 1 ? joint : end;
            float t = s <= 1 ? s : s - 1;
            return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
        }

        float[] direction(float s) {
            float[] a = s <= 1 ? root : joint, b = s <= 1 ? joint : end;
            float[] d = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
            float len = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            if (len < 1e-5f) return new float[] {0, 1, 0};
            return new float[] {d[0] / len, d[1] / len, d[2] / len};
        }

        /** The angle around the limb, as a fraction of a turn, 0 at the front. */
        float angleU(Vector3f v) {
            float s = param(v);
            float[] c = point(Math.max(0, Math.min(2, s)));
            float[] d = direction(s);
            float[][] basis = basis(d);
            float x = v.x - c[0], y = v.y - c[1], z = v.z - c[2];
            float a = x * basis[0][0] + y * basis[0][1] + z * basis[0][2];
            float b = x * basis[1][0] + y * basis[1][1] + z * basis[1][2];
            return (float) (Math.atan2(a, b) / (Math.PI * 2));
        }

        private static float project(float[] a, float[] b, Vector3f v) {
            float dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
            float len2 = dx * dx + dy * dy + dz * dz;
            if (len2 < 1e-8f) return 0;
            return ((v.x - a[0]) * dx + (v.y - a[1]) * dy + (v.z - a[2]) * dz) / len2;
        }

        private static float segDistance(float[] a, float[] b, Vector3f v, float t) {
            float tc = Math.max(0, Math.min(1, t));
            float x = a[0] + (b[0] - a[0]) * tc - v.x, y = a[1] + (b[1] - a[1]) * tc - v.y, z = a[2] + (b[2] - a[2]) * tc - v.z;
            return (float) Math.sqrt(x * x + y * y + z * z);
        }
    }

    /** Two directions across an axis: [side, front]; for a vertical axis the side is +X and the front -Z. */
    static float[][] basis(float[] axis) {
        float[] ref = Math.abs(axis[2]) < 0.9f ? new float[] {0, 0, -1} : new float[] {1, 0, 0};
        // front: the reference with the axis taken out
        float dot = ref[0] * axis[0] + ref[1] * axis[1] + ref[2] * axis[2];
        float[] front = {ref[0] - axis[0] * dot, ref[1] - axis[1] * dot, ref[2] - axis[2] * dot};
        normalize(front);
        float[] side = cross(front, axis);
        normalize(side);
        // keep the side pointing to +X when the axis points down
        if (side[0] < 0 && Math.abs(axis[1]) > 0.5f) {
            side[0] = -side[0];
            side[1] = -side[1];
            side[2] = -side[2];
        }
        return new float[][] {side, front};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static void normalize(float[] v) {
        float len = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (len < 1e-8f) return;
        v[0] /= len;
        v[1] /= len;
        v[2] /= len;
    }

    // the mesh builder -----------------------------------------------------------------------------------------------

    static final class Builder {
        final CharacterPack pack;
        final Body body;
        final Floats pos = new Floats(), nrm = new Floats(), uv = new Floats(), sh = new Floats();
        final Bytes pa = new Bytes(), pb = new Bytes();
        final Ints idx = new Ints();
        /** the rings made so far: center line, radii, axis and basis, for points on them */
        final List<float[][]> rings = new ArrayList<>();

        Builder(CharacterPack pack, Body body) {
            this.pack = pack;
            this.body = body;
        }

        private int vertex(float x, float y, float z, float nx, float ny, float nz, float u, float v, int a, int b, float share) {
            pos.add(x, y, z);
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len > 1e-6f) {
                nx /= len;
                ny /= len;
                nz /= len;
            }
            nrm.add(nx, ny, nz);
            uv.add(u, v);
            pa.add((byte) a);
            pb.add((byte) b);
            sh.add(share);
            return sh.size - 1;
        }

        /** A vertex of a rigid piece: it follows the nearest vertex of the body among these parts. */
        private int rigid(float x, float y, float z, float nx, float ny, float nz, float u, float v, int[] parts) {
            int near = nearest(x, y, z, parts);
            int a = near < 0 ? parts[0] : pack.partA[near], b = near < 0 ? parts[0] : pack.partB[near];
            float s = near < 0 ? 1 : pack.share[near];
            return vertex(x, y, z, nx, ny, nz, u, v, a, b, s);
        }

        private int nearest(float x, float y, float z, int[] parts) {
            int best = -1;
            float bestD = Float.MAX_VALUE;
            float[] p = pack.positions;
            for (int v = 0; v < body.n; v++) {
                if (body.swinging[v]) continue;
                int part = pack.partA[v];
                boolean ok = false;
                for (int q : parts) ok |= part == q;
                if (!ok) continue;
                float dx = p[v * 3] - x, dy = p[v * 3 + 1] - y, dz = p[v * 3 + 2] - z;
                float d = dx * dx + dy * dy + dz * dz;
                if (d < bestD) {
                    bestD = d;
                    best = v;
                }
            }
            return best;
        }

        private void tri(int a, int b, int c) {
            idx.add(a);
            idx.add(b);
            idx.add(c);
        }

        private static float rowV(int row, float v) {
            // half a texel in from the edges of the row so linear filtering does not bleed into the next
            float inset = 0.5f / GearAtlas.ROW_HEIGHT;
            v = Math.max(inset, Math.min(1 - inset, v));
            return (row + v) / ROWS;
        }

        /**
         * A shell over a region of the body: its triangles, cut where any of the limits goes below zero, pushed out
         * by {@code offset} along the normals. {@code u} is in turns (the atlas repeats across), {@code v} 0 to 1
         * inside the row.
         */
        void shell(boolean[] region, float offset, int row, Field u, Field v, Field... limits) {
            float[] p = pack.positions, n = pack.normals;
            int[] ind = pack.indices;
            Vector3f tmp = new Vector3f();
            for (int t = 0; t + 2 < ind.length; t += 3) {
                int a = ind[t], b = ind[t + 1], c = ind[t + 2];
                if (!region[a] || !region[b] || !region[c]) continue;
                List<float[]> poly = new ArrayList<>(6);
                for (int k : new int[] {a, b, c}) {
                    // x y z nx ny nz partA partB share
                    poly.add(new float[] {p[k * 3], p[k * 3 + 1], p[k * 3 + 2], n[k * 3], n[k * 3 + 1], n[k * 3 + 2],
                        pack.partA[k], pack.partB[k], pack.share[k]});
                }
                boolean empty = false;
                for (Field limit : limits) {
                    poly = clip(poly, limit, tmp);
                    if (poly.size() < 3) {
                        empty = true;
                        break;
                    }
                }
                if (empty) continue;
                // u of the corners, unwrapped so a triangle across the seam does not stretch over the whole atlas
                float[] us = new float[poly.size()];
                for (int i = 0; i < us.length; i++) {
                    float[] q = poly.get(i);
                    us[i] = u.at(tmp.set(q[0], q[1], q[2]));
                    if (i > 0) {
                        while (us[i] - us[0] > 0.5f) us[i] -= 1;
                        while (us[i] - us[0] < -0.5f) us[i] += 1;
                    }
                }
                int first = -1, prev = -1;
                for (int i = 0; i < poly.size(); i++) {
                    float[] q = poly.get(i);
                    float vv = v.at(tmp.set(q[0], q[1], q[2]));
                    int id = vertex(q[0] + q[3] * offset, q[1] + q[4] * offset, q[2] + q[5] * offset, q[3], q[4], q[5],
                        us[i], rowV(row, vv), (int) q[6], (int) q[7], q[8]);
                    if (i == 0) first = id;
                    else if (i >= 2) tri(first, prev, id);
                    prev = id;
                }
            }
        }

        /** Sutherland-Hodgman: keeps the part of a polygon where the field is at least zero. */
        private static List<float[]> clip(List<float[]> poly, Field f, Vector3f tmp) {
            List<float[]> out = new ArrayList<>(poly.size() + 2);
            int m = poly.size();
            for (int i = 0; i < m; i++) {
                float[] cur = poly.get(i), next = poly.get((i + 1) % m);
                float fc = f.at(tmp.set(cur[0], cur[1], cur[2])), fn = f.at(tmp.set(next[0], next[1], next[2]));
                if (fc >= 0) out.add(cur);
                if ((fc >= 0) != (fn >= 0)) {
                    float t = fc / (fc - fn);
                    float[] q = new float[9];
                    for (int k = 0; k < 6; k++) q[k] = cur[k] + (next[k] - cur[k]) * t;
                    // the weights of whichever end is nearer
                    float[] w = t < 0.5f ? cur : next;
                    q[6] = w[6];
                    q[7] = w[7];
                    q[8] = w[8];
                    out.add(q);
                }
            }
            return out;
        }

        /** A band around the torso at a height with these radii (32 directions). Returns the ring's index. */
        int ring(float[] radius, float y, float height, float thickness, int row, float gap, int[] parts) {
            return ringTilted(radius, y, 0, height, thickness, row, gap, parts);
        }

        /** As {@link #ring}, the band tilted down on the left by {@code tilt} radians (a belt slung low). */
        int ringTilted(float[] radius, float y, float tilt, float height, float thickness, int row, float gap, int[] parts) {
            // props sticking out (rigging, weapons, wings) must not blow the band up
            float[] sorted = radius.clone();
            Arrays.sort(sorted);
            float cap = sorted[sorted.length / 2] * 1.3f;
            radius = radius.clone();
            for (int i = 0; i < radius.length; i++) radius[i] = Math.min(radius[i], cap);
            int segments = 48;
            float[][] center = new float[segments][];
            float[][] dir = new float[segments][];
            float[] r = new float[segments];
            for (int i = 0; i < segments; i++) {
                float a = (float) (i * Math.PI * 2 / segments);
                float[] d = body.outward(a);
                float ri = Body.sample(radius, a) + gap;
                // tilted: the band drops on the left side (+X) by tan(tilt) of its distance from the middle
                float dy = (float) Math.tan(tilt) * d[0] * ri;
                center[i] = new float[] {body.cx, y + dy, body.cz};
                dir[i] = d;
                r[i] = ri;
            }
            return band(center, dir, r, new float[] {0, 1, 0}, height, thickness, row, parts);
        }

        /** A band around a limb at a point along it. */
        int limbRing(Limb limb, float s, float height, float thickness, int row, float gap) {
            float[] c = limb.point(s);
            float[] axis = limb.direction(s);
            float[][] basis = basis(axis);
            // fit: the outermost surface of the limb around that point
            float[] radius = new float[32];
            Vector3f p = new Vector3f();
            for (int v = 0; v < body.n; v++) {
                if (!limb.member(v) || body.swinging[v]) continue;
                p.set(pack.positions[v * 3], pack.positions[v * 3 + 1], pack.positions[v * 3 + 2]);
                float x = p.x - c[0], y = p.y - c[1], z = p.z - c[2];
                float along = x * axis[0] + y * axis[1] + z * axis[2];
                if (Math.abs(along) > 0.6f * PX) continue;
                float a = x * basis[0][0] + y * basis[0][1] + z * basis[0][2];
                float b = x * basis[1][0] + y * basis[1][1] + z * basis[1][2];
                float d = (float) Math.hypot(a, b);
                if (d > 4 * PX) continue;
                int bin = Body.bin((float) Math.atan2(a, b));
                radius[bin] = Math.max(radius[bin], d);
            }
            radius = Body.smooth(radius, 0, 1.2f * PX);
            // a finger or a cuff sticking out must not blow the ring up: no direction wider than the middle by much
            float[] sorted = radius.clone();
            Arrays.sort(sorted);
            float cap = sorted[sorted.length / 2] * 1.3f;
            for (int i = 0; i < radius.length; i++) radius[i] = Math.min(radius[i], cap);
            int segments = 32;
            float[][] center = new float[segments][];
            float[][] dir = new float[segments][];
            float[] r = new float[segments];
            for (int i = 0; i < segments; i++) {
                float a = (float) (i * Math.PI * 2 / segments);
                float sa = (float) Math.sin(a), ca = (float) Math.cos(a);
                dir[i] = new float[] {basis[0][0] * sa + basis[1][0] * ca, basis[0][1] * sa + basis[1][1] * ca, basis[0][2] * sa + basis[1][2] * ca};
                center[i] = c;
                r[i] = Body.sample(radius, a) + gap;
            }
            return band(center, dir, r, axis, height, thickness, row, limb.parts());
        }

        /** The band itself: outer, inner, upper and lower faces, each with its own vertices for crisp edges. */
        private int band(float[][] center, float[][] dir, float[] r, float[] axis, float height, float thickness, int row, int[] parts) {
            int segments = r.length;
            float h = height / 2;
            int[][] ids = new int[4][segments + 1];
            int[][] ids2 = new int[4][segments + 1];
            for (int i = 0; i <= segments; i++) {
                int k = i % segments;
                float[] c = center[k], d = dir[k];
                float u = i / (float) segments;
                float ri = r[k], ro = r[k] + thickness;
                float[] top = {-axis[0] * h, -axis[1] * h, -axis[2] * h}, bot = {axis[0] * h, axis[1] * h, axis[2] * h};
                float[][] corners = {
                    {c[0] + d[0] * ro + top[0], c[1] + d[1] * ro + top[1], c[2] + d[2] * ro + top[2]},
                    {c[0] + d[0] * ro + bot[0], c[1] + d[1] * ro + bot[1], c[2] + d[2] * ro + bot[2]},
                    {c[0] + d[0] * ri + bot[0], c[1] + d[1] * ri + bot[1], c[2] + d[2] * ri + bot[2]},
                    {c[0] + d[0] * ri + top[0], c[1] + d[1] * ri + top[1], c[2] + d[2] * ri + top[2]},
                };
                // outer face (0 -> 1), lower (1 -> 2), inner (2 -> 3), upper (3 -> 0)
                float[][] faceNormal = {d, axis, {-d[0], -d[1], -d[2]}, {-axis[0], -axis[1], -axis[2]}};
                float[] faceV0 = {0.08f, 0.92f, 0.92f, 0.0f}, faceV1 = {0.92f, 1.0f, 0.08f, 0.08f};
                for (int f = 0; f < 4; f++) {
                    float[] p0 = corners[f], p1 = corners[(f + 1) % 4];
                    float[] fn = faceNormal[f];
                    float uu = u * Math.max(1, Math.round(r[k] * 2 * Math.PI / (6 * PX)));
                    ids[f][i] = rigid(p0[0], p0[1], p0[2], fn[0], fn[1], fn[2], uu, rowV(row, faceV0[f]), parts);
                    ids2[f][i] = rigid(p1[0], p1[1], p1[2], fn[0], fn[1], fn[2], uu, rowV(row, faceV1[f]), parts);
                }
            }
            for (int f = 0; f < 4; f++) {
                for (int i = 0; i < segments; i++) {
                    int a = ids[f][i], b = ids2[f][i], c = ids2[f][i + 1], d = ids[f][i + 1];
                    tri(a, b, c);
                    tri(a, c, d);
                }
            }
            rings.add(new float[][] {flatten(center), flatten(dir), r, axis, {thickness, height}});
            return rings.size() - 1;
        }

        private static float[] flatten(float[][] rows) {
            float[] out = new float[rows.length * 3];
            for (int i = 0; i < rows.length; i++) System.arraycopy(rows[i], 0, out, i * 3, 3);
            return out;
        }

        /** A point on the outer face of a ring at an angle (in its own frame), {@code out} further out. */
        float[] ringPoint(int ring, float angle, float out) {
            float[][] data = rings.get(ring);
            int segments = data[2].length;
            float f = (float) (angle / (Math.PI * 2) * segments);
            int i = Math.floorMod((int) Math.floor(f), segments);
            float[] c = {data[0][i * 3], data[0][i * 3 + 1], data[0][i * 3 + 2]};
            float[] d = {data[1][i * 3], data[1][i * 3 + 1], data[1][i * 3 + 2]};
            float r = data[2][i] + data[4][0] + out;
            return new float[] {c[0] + d[0] * r, c[1] + d[1] * r, c[2] + d[2] * r};
        }

        float[] ringNormal(int ring, float angle) {
            float[][] data = rings.get(ring);
            int segments = data[2].length;
            int i = Math.floorMod((int) Math.floor(angle / (Math.PI * 2) * segments), segments);
            return new float[] {data[1][i * 3], data[1][i * 3 + 1], data[1][i * 3 + 2]};
        }

        /** A metal ring (torus) around {@code normal}. */
        void torus(float[] c, float[] normal, float big, float small, int[] parts) {
            float[] axis = normal.clone();
            normalize(axis);
            float[][] basis = basis(axis);
            int seg = 20, side = 8;
            int[][] ids = new int[seg + 1][side + 1];
            for (int i = 0; i <= seg; i++) {
                float a = (float) (i * Math.PI * 2 / seg);
                float[] radial = add(scale(basis[0], (float) Math.sin(a)), scale(basis[1], (float) Math.cos(a)));
                for (int j = 0; j <= side; j++) {
                    float b = (float) (j * Math.PI * 2 / side);
                    float[] nn = add(scale(radial, (float) Math.cos(b)), scale(axis, (float) Math.sin(b)));
                    float[] q = add(c, add(scale(radial, big), scale(nn, small)));
                    ids[i][j] = rigid(q[0], q[1], q[2], nn[0], nn[1], nn[2], i / (float) seg, rowV(ROW_METAL, j / (float) side), parts);
                }
            }
            for (int i = 0; i < seg; i++) {
                for (int j = 0; j < side; j++) {
                    tri(ids[i][j], ids[i + 1][j], ids[i + 1][j + 1]);
                    tri(ids[i][j], ids[i + 1][j + 1], ids[i][j + 1]);
                }
            }
        }

        /** A buckle: a rectangular metal frame facing {@code out}, its long side along {@code up}. */
        void buckle(float[] c, float[] out, float[] up, float width, float height, int[] parts) {
            float[] o = out.clone();
            normalize(o);
            float[] side = cross(up, o);
            normalize(side);
            float[] u = cross(o, side);
            float bar = 0.28f * width;
            float depth = 0.22f * width;
            box(add(c, scale(side, -(width - bar) / 2)), side, u, o, bar / 2, height / 2, depth, parts);
            box(add(c, scale(side, (width - bar) / 2)), side, u, o, bar / 2, height / 2, depth, parts);
            box(add(c, scale(u, -(height - bar) / 2)), side, u, o, width / 2, bar / 2, depth, parts);
            box(add(c, scale(u, (height - bar) / 2)), side, u, o, width / 2, bar / 2, depth, parts);
            // the prong across the middle
            box(c, side, u, o, width / 2, bar / 4, depth * 1.3f, parts);
        }

        private void box(float[] c, float[] x, float[] y, float[] z, float hx, float hy, float hz, int[] parts) {
            float[][] axes = {x, y, z};
            float[] half = {hx, hy, hz};
            for (int a = 0; a < 3; a++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    float[] nrmv = scale(axes[a], sign);
                    float[] e1 = axes[(a + 1) % 3], e2 = axes[(a + 2) % 3];
                    float h1 = half[(a + 1) % 3], h2 = half[(a + 2) % 3];
                    float[] fc = add(c, scale(nrmv, half[a]));
                    int[] q = new int[4];
                    float[][] corner = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
                    for (int k = 0; k < 4; k++) {
                        float[] pt = add(fc, add(scale(e1, corner[k][0] * h1), scale(e2, corner[k][1] * h2)));
                        q[k] = rigid(pt[0], pt[1], pt[2], nrmv[0], nrmv[1], nrmv[2], (corner[k][0] + 1) * 0.25f, rowV(ROW_METAL, (corner[k][1] + 1) * 0.5f), parts);
                    }
                    if (sign > 0) {
                        tri(q[0], q[1], q[2]);
                        tri(q[0], q[2], q[3]);
                    } else {
                        tri(q[0], q[2], q[1]);
                        tri(q[0], q[3], q[2]);
                    }
                }
            }
        }

        /** A cone standing on the surface along {@code out}. */
        void spike(float[] base, float[] out, float length, float radius, int[] parts) {
            float[] axis = out.clone();
            normalize(axis);
            float[][] basis = basis(axis);
            int sides = 8;
            float[] tip = add(base, scale(axis, length));
            for (int i = 0; i < sides; i++) {
                float a0 = (float) (i * Math.PI * 2 / sides), a1 = (float) ((i + 1) * Math.PI * 2 / sides);
                float[] r0 = add(scale(basis[0], (float) Math.sin(a0)), scale(basis[1], (float) Math.cos(a0)));
                float[] r1 = add(scale(basis[0], (float) Math.sin(a1)), scale(basis[1], (float) Math.cos(a1)));
                float[] p0 = add(base, scale(r0, radius)), p1 = add(base, scale(r1, radius));
                float slope = radius / length;
                float[] n0 = add(r0, scale(axis, slope)), n1 = add(r1, scale(axis, slope)), nm = add(add(r0, r1), scale(axis, 2 * slope));
                int a = rigid(p0[0], p0[1], p0[2], n0[0], n0[1], n0[2], i / (float) sides, rowV(ROW_METAL, 0.9f), parts);
                int b = rigid(p1[0], p1[1], p1[2], n1[0], n1[1], n1[2], (i + 1) / (float) sides, rowV(ROW_METAL, 0.9f), parts);
                int t = rigid(tip[0], tip[1], tip[2], nm[0], nm[1], nm[2], (i + 0.5f) / sides, rowV(ROW_METAL, 0.1f), parts);
                tri(a, b, t);
            }
        }

        /** A round stud: a low dome of metal. */
        void stud(float[] base, float[] out, float radius, int[] parts) {
            spike(base, out, radius * 0.8f, radius, parts);
        }

        /** A faceted gem hanging point down. */
        void gem(float[] c, float width, float length, int[] parts) {
            float[][] ring = new float[6][];
            for (int i = 0; i < 6; i++) {
                float a = (float) (i * Math.PI / 3);
                ring[i] = new float[] {c[0] + (float) Math.sin(a) * width / 2, c[1], c[2] - (float) Math.cos(a) * width / 2};
            }
            float[] top = {c[0], c[1] - length * 0.3f, c[2]}, bottom = {c[0], c[1] + length * 0.7f, c[2]};
            for (int i = 0; i < 6; i++) {
                float[] a = ring[i], b = ring[(i + 1) % 6];
                facet(a, b, top, ROW_GEM, parts);
                facet(b, a, bottom, ROW_GEM, parts);
            }
        }

        private void facet(float[] a, float[] b, float[] c, int row, int[] parts) {
            float[] e1 = {b[0] - a[0], b[1] - a[1], b[2] - a[2]}, e2 = {c[0] - a[0], c[1] - a[1], c[2] - a[2]};
            float[] fn = cross(e1, e2);
            normalize(fn);
            // facing out of the gem's middle
            float[] mid = {(a[0] + b[0] + c[0]) / 3, (a[1] + b[1] + c[1]) / 3, (a[2] + b[2] + c[2]) / 3};
            int i0 = rigid(a[0], a[1], a[2], fn[0], fn[1], fn[2], 0.1f, rowV(row, 0.2f), parts);
            int i1 = rigid(b[0], b[1], b[2], fn[0], fn[1], fn[2], 0.4f, rowV(row, 0.2f), parts);
            int i2 = rigid(c[0], c[1], c[2], fn[0], fn[1], fn[2], 0.25f, rowV(row, 0.8f), parts);
            tri(i0, i1, i2);
        }

        /** A tapering post (a stiletto heel) between two points. */
        void taper(float[] top, float[] bottom, float r0, float r1, int row, int[] parts) {
            float[] axis = {bottom[0] - top[0], bottom[1] - top[1], bottom[2] - top[2]};
            normalize(axis);
            float[][] basis = basis(axis);
            int sides = 8;
            int[] a = new int[sides + 1], b = new int[sides + 1];
            for (int i = 0; i <= sides; i++) {
                float ang = (float) (i * Math.PI * 2 / sides);
                float[] r = add(scale(basis[0], (float) Math.sin(ang)), scale(basis[1], (float) Math.cos(ang)));
                float[] p0 = add(top, scale(r, r0)), p1 = add(bottom, scale(r, r1));
                a[i] = rigid(p0[0], p0[1], p0[2], r[0], r[1], r[2], i / (float) sides, rowV(row, 0.2f), parts);
                b[i] = rigid(p1[0], p1[1], p1[2], r[0], r[1], r[2], i / (float) sides, rowV(row, 0.95f), parts);
            }
            for (int i = 0; i < sides; i++) {
                tri(a[i], b[i], b[i + 1]);
                tri(a[i], b[i + 1], a[i + 1]);
            }
            // the tip
            int c = rigid(bottom[0], bottom[1], bottom[2], axis[0], axis[1], axis[2], 0.5f, rowV(row, 0.98f), parts);
            for (int i = 0; i < sides; i++) tri(b[i], c, b[i + 1]);
        }

        /** A chain of links hanging between two points, drooping by {@code sag} in the middle. */
        void chainLinks(float[] from, float[] to, float sag, int links, float size, int[] parts) {
            for (int i = 0; i < links; i++) {
                float t = (i + 0.5f) / links;
                float[] p = lerp(from, to, t);
                // a parabola close enough to a catenary for a short chain
                p[1] += sag * 4 * t * (1 - t);
                float[] q = lerp(from, to, Math.min(1, t + 0.02f));
                q[1] += sag * 4 * (t + 0.02f) * (1 - t - 0.02f);
                float[] tangent = {q[0] - p[0], q[1] - p[1], q[2] - p[2]};
                normalize(tangent);
                // links alternate between lying flat and standing up
                float[] flat = cross(tangent, new float[] {0, 1, 0});
                normalize(flat);
                float[] up = cross(flat, tangent);
                float[] normal = (i & 1) == 0 ? up : flat;
                link(p, normal, tangent, size, parts);
            }
        }

        /** One oval link: a torus stretched along the chain. */
        private void link(float[] c, float[] normal, float[] along, float size, int[] parts) {
            float[] axis = normal.clone();
            normalize(axis);
            float[] x = along.clone();
            float d = x[0] * axis[0] + x[1] * axis[1] + x[2] * axis[2];
            x = new float[] {x[0] - axis[0] * d, x[1] - axis[1] * d, x[2] - axis[2] * d};
            normalize(x);
            float[] y = cross(axis, x);
            int seg = 10, side = 5;
            float wire = size * 0.28f;
            int[][] ids = new int[seg + 1][side + 1];
            for (int i = 0; i <= seg; i++) {
                float a = (float) (i * Math.PI * 2 / seg);
                float[] radial = add(scale(x, (float) Math.cos(a)), scale(y, (float) Math.sin(a)));
                float[] centerLine = add(c, add(scale(x, (float) Math.cos(a) * size * 0.95f), scale(y, (float) Math.sin(a) * size * 0.55f)));
                for (int j = 0; j <= side; j++) {
                    float b = (float) (j * Math.PI * 2 / side);
                    float[] nn = add(scale(radial, (float) Math.cos(b)), scale(axis, (float) Math.sin(b)));
                    float[] q = add(centerLine, scale(nn, wire));
                    ids[i][j] = rigid(q[0], q[1], q[2], nn[0], nn[1], nn[2], i / (float) seg, rowV(ROW_METAL, j / (float) side), parts);
                }
            }
            for (int i = 0; i < seg; i++) {
                for (int j = 0; j < side; j++) {
                    tri(ids[i][j], ids[i + 1][j], ids[i + 1][j + 1]);
                    tri(ids[i][j], ids[i + 1][j + 1], ids[i][j + 1]);
                }
            }
        }

        private static float[] add(float[] a, float[] b) {
            return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
        }

        private static float[] scale(float[] a, float s) {
            return new float[] {a[0] * s, a[1] * s, a[2] * s};
        }

        private static float[] lerp(float[] a, float[] b, float t) {
            return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
        }
    }

    // growable arrays ------------------------------------------------------------------------------------------------

    static final class Floats {
        float[] data = new float[1024];
        int size;

        void add(float... values) {
            if (size + values.length > data.length) data = Arrays.copyOf(data, Math.max(data.length * 2, size + values.length));
            System.arraycopy(values, 0, data, size, values.length);
            size += values.length;
        }

        float[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }

    static final class Ints {
        int[] data = new int[1024];
        int size;

        void add(int v) {
            if (size == data.length) data = Arrays.copyOf(data, data.length * 2);
            data[size++] = v;
        }

        int[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }

    static final class Bytes {
        byte[] data = new byte[1024];
        int size;

        void add(byte v) {
            if (size == data.length) data = Arrays.copyOf(data, data.length * 2);
            data[size++] = v;
        }

        byte[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }
}
