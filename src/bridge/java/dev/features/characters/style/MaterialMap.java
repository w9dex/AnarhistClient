package dev.features.characters.style;

/**
 * The second texture of a styled character: per texel how the material shader lights it. Red is the smoothness,
 * green the metalness, blue the anisotropy (satin and hair), alpha the clear coat (latex, wet looks, gems).
 */
public final class MaterialMap {
    private MaterialMap() {
    }

    /** ARGB of a material texel, every value 0 to 1. */
    public static int pack(float smooth, float metal, float aniso, float coat) {
        return byteOf(coat) << 24 | byteOf(smooth) << 16 | byteOf(metal) << 8 | byteOf(aniso);
    }

    private static int byteOf(float v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 255);
    }

    /** Skin: a soft satin sheen, no coat. */
    public static final int SKIN = pack(0.42f, 0, 0, 0.04f);
    /** Hair: anisotropic bands of light along the strands. */
    public static final int HAIR = pack(0.62f, 0, 0.75f, 0.05f);
    /** What no triangle of the mesh uses. */
    public static final int NONE = pack(0.2f, 0, 0, 0);

    /** A small hash noise, 0 to 1, stable per texel. */
    public static float noise(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFF) / 65535f;
    }

    /** Smooth value noise on a grid of {@code cell} texels, 0 to 1. */
    public static float valueNoise(int x, int y, int cell, int seed) {
        int gx = Math.floorDiv(x, cell), gy = Math.floorDiv(y, cell);
        float fx = (x - gx * cell) / (float) cell, fy = (y - gy * cell) / (float) cell;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = noise(gx, gy, seed), b = noise(gx + 1, gy, seed), c = noise(gx, gy + 1, seed), d = noise(gx + 1, gy + 1, seed);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    /**
     * The texel of a material with its surface detail baked in: the grain of leather, the faint orange peel of
     * latex, the weave of satin.
     */
    public static int detailed(CharacterStyle.Material m, int x, int y) {
        float smooth = m.smooth, aniso = m.aniso, coat = m.coat;
        switch (m) {
            case LEATHER -> {
                // pebbled grain: cells of brighter tops and dark creases between them
                float grain = valueNoise(x, y, 3, 11) * 0.6f + valueNoise(x, y, 7, 23) * 0.4f;
                float crease = noise(x, y, 5) < 0.06f ? -0.25f : 0;
                smooth = m.smooth + (grain - 0.5f) * 0.32f + crease;
                coat = m.coat * grain;
            }
            case LATEX -> smooth = m.smooth - valueNoise(x, y, 9, 31) * 0.05f;
            case WET -> {
                // a few drops and runs catching sharper light
                float drop = valueNoise(x, y, 4, 41);
                smooth = Math.min(1, m.smooth + (drop > 0.78f ? 0.03f : -0.04f * drop));
                coat = Math.min(1, m.coat + (drop > 0.8f ? 0.15f : 0));
            }
            case SATIN -> {
                // the weave: fine stripes of brighter and duller thread
                float weave = ((x + y) & 1) == 0 ? 0.04f : -0.04f;
                smooth = m.smooth + weave + (valueNoise(x, y, 12, 53) - 0.5f) * 0.1f;
                aniso = m.aniso * (0.85f + 0.15f * valueNoise(x, y, 6, 61));
            }
            case METAL -> smooth = m.smooth - noise(x, y, 71) * 0.06f;
            default -> {
            }
        }
        return pack(smooth, m.metal, aniso, coat);
    }
}
