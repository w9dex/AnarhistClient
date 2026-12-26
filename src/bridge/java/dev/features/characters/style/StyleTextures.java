package dev.features.characters.style;

import dev.features.characters.CharacterPack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Restyles the textures of a character for its {@link CharacterStyle}: the clothes take the colors of the palette
 * (the face, the hair and the skin keep theirs) and a material map says what each texel is made of.
 * <p>
 * Which texel is what comes from the mesh: every triangle is drawn into the texture with the part of the body it
 * hangs on, so the head (face and hair) is known for sure; on the body, texels close to the color of the face's skin
 * are skin. The rest is cloth, grouped into a few colors (k-means in OKLab) that each get a role of the palette, so
 * a white collar on a black dress stays a different color from the dress, and the shading and the print inside each
 * group are kept.
 */
public final class StyleTextures {
    private StyleTextures() {
    }

    private static final byte UNUSED = 0, HEAD = 1, BODY = 2;

    /** A restyled texture: the colors and the material map, ARGB, the size of the original. */
    public record Result(int[] color, int[] material) {
    }

    public static Result restyle(CharacterPack pack, String texture, int[] argb, int width, int height, CharacterStyle style) {
        byte[] parts = partMap(pack, texture, width, height);
        int n = width * height;

        // the skin of the face: the head texels that look like skin
        float[] skin = skinColor(argb, parts);

        byte[] kind = new byte[n]; // 0 unused, 1 face skin, 2 hair, 3 body skin, 4 cloth
        List<Integer> clothTexels = new ArrayList<>();
        float[] lab = new float[3];
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            if ((c >>> 24) < 16 || parts[i] == UNUSED) continue;
            oklab(c, lab);
            boolean skinLike = isSkinLike(c) && distance(lab, skin) < 0.075f;
            if (parts[i] == HEAD) kind[i] = (byte) (skinLike ? 1 : 2);
            else if (skinLike) kind[i] = 3;
            else {
                kind[i] = 4;
                clothTexels.add(i);
            }
        }

        int k = Math.min(6, Math.max(1, clothTexels.size() / 64));
        float[][] centers = new float[k][3];
        int[] assignment = new int[n];
        Arrays.fill(assignment, -1);
        int[] counts = new int[k];
        float[] meanLum = new float[k];
        if (!clothTexels.isEmpty()) {
            kmeans(argb, clothTexels, centers);
            for (int i : clothTexels) {
                oklab(argb[i], lab);
                int best = nearest(centers, lab);
                assignment[i] = best;
                counts[best]++;
                meanLum[best] += lab[0];
            }
            for (int c = 0; c < k; c++) if (counts[c] > 0) meanLum[c] /= counts[c];
        }

        // roles by tone, so the design of the outfit survives: dark cloth turns into the deep near black of the
        // palette (and gets the gloss of the concept), the middle tones into the main color, bright and colorful
        // parts into the accent, white into the trim, gold and brass into metal
        int[] roleColor = new int[k];
        CharacterStyle.Material[] roleMaterial = new CharacterStyle.Material[k];
        Integer[] byTone = new Integer[k];
        for (int i = 0; i < k; i++) byTone[i] = i;
        Arrays.sort(byTone, (a, b) -> Float.compare(centers[a][0], centers[b][0]));
        int total = 0;
        for (int c = 0; c < k; c++) total += counts[c];
        int deepColor = GearAtlas.mix(style.deep, style.base, 0.06f);
        int mostColorful = -1;
        float bestChroma = 0.1f;
        for (int c = 0; c < k; c++) {
            float chroma = (float) Math.hypot(centers[c][1], centers[c][2]);
            if (counts[c] > total / 50 && chroma > bestChroma) {
                bestChroma = chroma;
                mostColorful = c;
            }
        }
        float seen = 0;
        boolean anyAccent = false;
        for (Integer c : byTone) {
            float L = centers[c][0], chroma = (float) Math.hypot(centers[c][1], centers[c][2]);
            float hue = (float) Math.toDegrees(Math.atan2(centers[c][2], centers[c][1]));
            float share = total == 0 ? 0 : (seen + counts[c] * 0.5f) / total;
            seen += counts[c];
            if (chroma > 0.07f && L > 0.6f && hue > 60 && hue < 105) {
                roleColor[c] = style.metal;
                roleMaterial[c] = CharacterStyle.Material.METAL;
            } else if (L < 0.44f) {
                roleColor[c] = deepColor;
                roleMaterial[c] = style.cloth;
            } else if (L > 0.86f && chroma < 0.05f && counts[c] < total * 0.22f) {
                roleColor[c] = style.trim;
                roleMaterial[c] = CharacterStyle.Material.SATIN;
            } else if (c == mostColorful || (share > 0.8f && chroma > 0.06f) || L > 0.86f) {
                roleColor[c] = style.accentColor;
                roleMaterial[c] = style.accent;
                anyAccent = true;
            } else {
                roleColor[c] = style.base;
                roleMaterial[c] = style.cloth;
            }
        }
        // an outfit of only dark and light still gets its accent: the brightest group that is not trim or metal
        if (!anyAccent) {
            for (int q = byTone.length - 1; q >= 0; q--) {
                int c = byTone[q];
                if (roleMaterial[c] != CharacterStyle.Material.METAL && roleColor[c] != style.trim && roleColor[c] != deepColor && counts[c] > 0) {
                    roleColor[c] = style.accentColor;
                    roleMaterial[c] = style.accent;
                    break;
                }
            }
        }

        int[] color = new int[n];
        int[] material = new int[n];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int c = argb[i];
                switch (kind[i]) {
                    case 1, 3 -> {
                        color[i] = c;
                        material[i] = MaterialMap.SKIN;
                    }
                    case 2 -> {
                        color[i] = c;
                        material[i] = MaterialMap.HAIR;
                    }
                    case 4 -> {
                        int g = assignment[i];
                        oklab(c, lab);
                        color[i] = recolor(c, lab[0], meanLum[g], roleColor[g], style.trim);
                        material[i] = MaterialMap.detailed(roleMaterial[g], x, y);
                    }
                    default -> {
                        color[i] = c;
                        material[i] = MaterialMap.NONE;
                    }
                }
            }
        }
        return new Result(color, material);
    }

    /**
     * A texel of a group in the color of its role: its brightness against the group's mean keeps the folds, seams
     * and prints, highlights lean to the trim color so they read as shine instead of grey.
     */
    private static int recolor(int original, float lum, float groupLum, int role, int trim) {
        float ratio = (lum + 0.04f) / (groupLum + 0.04f);
        float shade = (float) Math.pow(ratio, 1.6);
        shade = Math.max(0.15f, Math.min(2.4f, shade));
        float lift = Math.max(0, lum - groupLum) * 0.45f;
        float r = ((role >> 16) & 0xFF) / 255f * shade + ((trim >> 16) & 0xFF) / 255f * lift;
        float g = ((role >> 8) & 0xFF) / 255f * shade + ((trim >> 8) & 0xFF) / 255f * lift;
        float b = (role & 0xFF) / 255f * shade + (trim & 0xFF) / 255f * lift;
        // dark palettes would crush the detail: keep a floor that still shows the folds
        float floor = 0.02f * ratio;
        r = Math.max(r, floor);
        g = Math.max(g, floor);
        b = Math.max(b, floor);
        return (original & 0xFF000000) | to8(r) << 16 | to8(g) << 8 | to8(b);
    }

    private static int to8(float v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 255);
    }

    /** Draws every triangle of the texture into a map of which part of the body each texel belongs to. */
    private static byte[] partMap(CharacterPack pack, String texture, int width, int height) {
        // the head and the body drawn apart: where both use the same texels (a helmet or mask sharing the
        // suit's texture) it is the body's cloth, the head only keeps the texels it has to itself
        byte[] head = draw(pack, texture, width, height, true);
        byte[] body = draw(pack, texture, width, height, false);
        byte[] map = new byte[width * height];
        for (int i = 0; i < map.length; i++) map[i] = body[i] != 0 ? BODY : head[i] != 0 ? HEAD : UNUSED;
        return map;
    }

    private static byte[] draw(CharacterPack pack, String texture, int width, int height, boolean headOnly) {
        byte[] map = new byte[width * height];
        float[] uv = pack.uvs;
        for (CharacterPack.Chunk chunk : pack.chunks) {
            if (!chunk.texture().equals(texture)) continue;
            int end = Math.min(pack.indices.length, chunk.start() + chunk.count());
            for (int t = chunk.start(); t + 2 < end; t += 3) {
                int a = pack.indices[t], b = pack.indices[t + 1], c = pack.indices[t + 2];
                boolean head = isHead(pack, a) || isHead(pack, b) || isHead(pack, c);
                if (head != headOnly) continue;
                byte value = 1;
                // the triangle may sit on any repeat of the texture: move it next to the first tile
                float ox = (float) Math.floor(uv[a * 2]), oy = (float) Math.floor(uv[a * 2 + 1]);
                fill(map, width, height,
                    (uv[a * 2] - ox) * width, (uv[a * 2 + 1] - oy) * height,
                    (uv[b * 2] - ox) * width, (uv[b * 2 + 1] - oy) * height,
                    (uv[c * 2] - ox) * width, (uv[c * 2 + 1] - oy) * height, value);
            }
        }
        return map;
    }

    private static boolean isHead(CharacterPack pack, int v) {
        return pack.partA[v] == CharacterPack.HEAD && pack.share[v] > 0.5f;
    }

    /** Fills a triangle, grown by about a texel so the edges of UV islands are covered. */
    private static void fill(byte[] map, int w, int h, float x0, float y0, float x1, float y1, float x2, float y2, byte value) {
        int minX = (int) Math.floor(Math.min(x0, Math.min(x1, x2))) - 1, maxX = (int) Math.ceil(Math.max(x0, Math.max(x1, x2))) + 1;
        int minY = (int) Math.floor(Math.min(y0, Math.min(y1, y2))) - 1, maxY = (int) Math.ceil(Math.max(y0, Math.max(y1, y2))) + 1;
        float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
        if (Math.abs(area) < 1e-6f || maxX - minX > w * 2 || maxY - minY > h * 2) return;
        float pad = 1.2f;
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                float px = x + 0.5f, py = y + 0.5f;
                float e0 = edge(x0, y0, x1, y1, px, py, area), e1 = edge(x1, y1, x2, y2, px, py, area), e2 = edge(x2, y2, x0, y0, px, py, area);
                if (e0 < -pad || e1 < -pad || e2 < -pad) continue;
                int tx = Math.floorMod(x, w), ty = Math.floorMod(y, h);
                map[ty * w + tx] = value;
            }
        }
    }

    /** Signed distance in texels of a point inside the edge a-b (positive inside), whatever the winding. */
    private static float edge(float ax, float ay, float bx, float by, float px, float py, float area) {
        float len = (float) Math.hypot(bx - ax, by - ay);
        if (len < 1e-6f) return 0;
        float cross = (bx - ax) * (py - ay) - (by - ay) * (px - ax);
        return (area > 0 ? cross : -cross) / len;
    }

    private static boolean isSkinLike(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return r >= g + 3 && g >= b - 6 && r - b > 14 && r > 110;
    }

    /** No skin to look for: far from every color. */
    private static final float[] NO_SKIN = {-10, 0, 0};

    private static float[] skinColor(int[] argb, byte[] parts) {
        List<float[]> samples = new ArrayList<>();
        float[] lab = new float[3];
        for (int i = 0; i < argb.length; i += 3) {
            if (parts[i] != HEAD || (argb[i] >>> 24) < 128 || !isSkinLike(argb[i])) continue;
            oklab(argb[i], lab);
            if (lab[0] > 0.6f) samples.add(lab.clone());
        }
        if (samples.isEmpty()) return NO_SKIN;
        // the median of each axis: hair highlights and lips do not pull it away
        float[] out = new float[3];
        float[] axis = new float[samples.size()];
        for (int a = 0; a < 3; a++) {
            for (int i = 0; i < axis.length; i++) axis[i] = samples.get(i)[a];
            Arrays.sort(axis);
            out[a] = axis[axis.length / 2];
        }
        // a face of skin is warm: a white mask or a helmet is not, then nothing on the body counts as skin
        if (Math.hypot(out[1], out[2]) < 0.018f || out[1] < 0.004f) return NO_SKIN;
        return out;
    }

    private static void kmeans(int[] argb, List<Integer> texels, float[][] centers) {
        int k = centers.length;
        // a sample is plenty, spread evenly
        int step = Math.max(1, texels.size() / 24000);
        List<float[]> points = new ArrayList<>();
        for (int i = 0; i < texels.size(); i += step) {
            float[] p = new float[3];
            oklab(argb[texels.get(i)], p);
            points.add(p);
        }
        // seeds: k-means++ style, the farthest points one after another
        centers[0] = points.get(points.size() / 2).clone();
        for (int c = 1; c < k; c++) {
            float bestD = -1;
            float[] best = points.get(0);
            for (int i = 0; i < points.size(); i += 7) {
                float[] p = points.get(i);
                float d = Float.MAX_VALUE;
                for (int j = 0; j < c; j++) d = Math.min(d, distance(p, centers[j]));
                if (d > bestD) {
                    bestD = d;
                    best = p;
                }
            }
            centers[c] = best.clone();
        }
        for (int iteration = 0; iteration < 10; iteration++) {
            float[][] sum = new float[k][3];
            int[] count = new int[k];
            for (float[] p : points) {
                int c = nearest(centers, p);
                sum[c][0] += p[0];
                sum[c][1] += p[1];
                sum[c][2] += p[2];
                count[c]++;
            }
            for (int c = 0; c < k; c++) {
                if (count[c] == 0) continue;
                centers[c][0] = sum[c][0] / count[c];
                centers[c][1] = sum[c][1] / count[c];
                centers[c][2] = sum[c][2] / count[c];
            }
        }
    }

    private static int nearest(float[][] centers, float[] p) {
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int c = 0; c < centers.length; c++) {
            float d = distance(p, centers[c]);
            if (d < bestD) {
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    private static float distance(float[] a, float[] b) {
        float dl = a[0] - b[0], da = a[1] - b[1], db = a[2] - b[2];
        return (float) Math.sqrt(dl * dl + da * da + db * db);
    }

    /** sRGB to OKLab. */
    static void oklab(int argb, float[] out) {
        float r = linear(((argb >> 16) & 0xFF) / 255f), g = linear(((argb >> 8) & 0xFF) / 255f), b = linear((argb & 0xFF) / 255f);
        float l = (float) Math.cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b);
        float m = (float) Math.cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b);
        float s = (float) Math.cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b);
        out[0] = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s;
        out[1] = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s;
        out[2] = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s;
    }

    private static float linear(float c) {
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4);
    }
}
