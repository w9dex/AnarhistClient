package dev.features.characters.style;

import dev.features.characters.style.CharacterStyle.Material;

/**
 * The texture of the gear, painted for one style: eight rows, each the full width so the shells and bands can wrap
 * around (u in turns, repeating). Row by row: the corset (boning, a laced front with grommets), the boots (a zip
 * down the back, the sole), the gloves (seams), the straps and the bands (stitched edges), metal (brushed), the gem
 * (facets) and the trim. The material map is painted alongside.
 */
public final class GearAtlas {
    public static final int WIDTH = 512, ROW_HEIGHT = 128, HEIGHT = ROW_HEIGHT * Gear.ROWS;

    public final int[] color = new int[WIDTH * HEIGHT];
    public final int[] material = new int[WIDTH * HEIGHT];

    public GearAtlas(CharacterStyle style) {
        Material cloth = style.cloth == Material.MATTE ? Material.LATEX : style.cloth;
        Material shine = cloth == Material.SATIN ? Material.LATEX : cloth;
        Material leather = style.cloth == Material.LATEX || style.accent == Material.LATEX ? Material.LATEX : Material.LEATHER;
        boolean accentGloves = style.quirk > 0.8f;
        int gloveColor = accentGloves ? style.accentColor : mix(style.deep, style.base, 0.06f);
        int bootColor = mix(style.deep, style.base, style.quirk < 0.15f ? 0.8f : 0.06f);
        for (int y = 0; y < HEIGHT; y++) {
            int row = y / ROW_HEIGHT;
            float v = (y % ROW_HEIGHT + 0.5f) / ROW_HEIGHT;
            for (int x = 0; x < WIDTH; x++) {
                float u = (x + 0.5f) / WIDTH;
                int i = y * WIDTH + x;
                switch (row) {
                    case Gear.ROW_CORSET -> corset(i, x, y, u, v, style, cloth);
                    case Gear.ROW_BOOT -> boot(i, x, y, u, v, style, shine, bootColor);
                    case Gear.ROW_GLOVE -> glove(i, x, y, u, v, style, shine == Material.LEATHER ? Material.LATEX : shine, gloveColor);
                    case Gear.ROW_STRAP -> strap(i, x, y, u, v, style.accentColor == style.trim ? style.base : mix(style.deep, style.accentColor, 0.25f), style.trim, leather);
                    case Gear.ROW_BAND -> strap(i, x, y, u, v, mix(style.deep, style.base, 0.3f), style.metal, leather);
                    case Gear.ROW_METAL -> metal(i, x, y, u, v, style.metal);
                    case Gear.ROW_GEM -> gem(i, x, y, u, v, style.accentColor);
                    default -> trim(i, x, y, u, v, style);
                }
            }
        }
    }

    private void corset(int i, int x, int y, float u, float v, CharacterStyle style, Material cloth) {
        int base = mix(style.base, style.deep, 0.55f);
        int c = shade(base, 0.85f + 0.3f * (1 - Math.abs(v - 0.45f) * 1.6f));
        Material m = cloth;
        // boning: thin raised channels every 1/14 of a turn, a little lighter, satin
        float bone = frac(u * 14 + 0.5f);
        if (Math.abs(bone - 0.5f) < 0.035f) {
            c = mix(c, style.trim, 0.12f);
            m = Material.SATIN;
        } else if (Math.abs(bone - 0.5f) < 0.06f) {
            c = shade(c, 0.7f);
        }
        // the laced front: a gap of the deep color, laces crossing in X, grommets down both edges
        float front = Math.abs(frac(u + 0.5f) - 0.5f); // 0 at the front
        float gap = 0.022f;
        if (front < gap + 0.012f) {
            if (front < gap) {
                c = shade(style.deep, 0.6f);
                m = Material.MATTE;
            }
            // laces: two diagonals per rung
            float rung = frac(v * 9);
            float across = (frac(u + 0.5f) - 0.5f) / gap; // -1 .. 1 over the gap
            float d1 = Math.abs(rung - (0.5f + across * 0.5f)), d2 = Math.abs(rung - (0.5f - across * 0.5f));
            if (front < gap && Math.min(d1, d2) < 0.09f) {
                c = shade(style.accentColor, 0.8f + 0.4f * (0.09f - Math.min(d1, d2)) / 0.09f);
                m = Material.SATIN;
            }
            // grommets: metal rings at the edges of the gap
            float ex = (front - gap - 0.004f) * WIDTH, ey = (frac(v * 9) - 0.5f) * ROW_HEIGHT / 9;
            float r = (float) Math.hypot(ex, ey);
            if (r < 3.2f && r > 1.2f) {
                c = shade(style.metal, 0.8f + 0.25f * (ey < 0 ? 1 : 0));
                m = Material.METAL;
            }
        }
        // panel seams at the sides and the back
        float seam = Math.abs(frac(u * 4) - 0.5f);
        if (seam > 0.495f) c = shade(c, 0.55f);
        put(i, x, y, c, m);
    }

    private void boot(int i, int x, int y, float u, float v, CharacterStyle style, Material m, int base) {
        int c = shade(base, 0.8f + 0.35f * v);
        Material mat = m;
        // a zip down the back: metal teeth in a dark tape
        float back = Math.abs(frac(u) - 0.5f);
        if (back < 0.01f) {
            boolean tooth = ((y / 3) & 1) == 0;
            c = tooth ? shade(style.metal, 0.9f) : shade(style.deep, 0.5f);
            mat = tooth ? Material.METAL : Material.MATTE;
        } else if (back < 0.016f) {
            c = shade(style.deep, 0.7f);
            mat = Material.LEATHER;
        }
        // seams up the sides
        if (Math.abs(frac(u * 2 + 0.25f) - 0.5f) > 0.497f) c = shade(c, 0.6f);
        // the sole
        if (v > 0.94f) {
            c = shade(style.deep, 0.5f);
            mat = Material.MATTE;
        } else if (v > 0.92f) {
            c = mix(c, style.metal, 0.3f);
        }
        put(i, x, y, c, mat);
    }

    private void glove(int i, int x, int y, float u, float v, CharacterStyle style, Material m, int base) {
        int c = shade(base, 0.85f + 0.2f * v);
        if (Math.abs(frac(u * 3) - 0.5f) > 0.496f) c = shade(c, 0.6f);
        put(i, x, y, c, m);
    }

    private void strap(int i, int x, int y, float u, float v, int base, int thread, Material m) {
        int c = base;
        Material mat = m;
        // rolled edges
        if (v < 0.1f || v > 0.9f) c = shade(c, 0.6f);
        // stitching: dashes along both edges
        boolean dash = (x & 7) < 5;
        if (dash && (Math.abs(v - 0.2f) < 0.035f || Math.abs(v - 0.8f) < 0.035f)) {
            c = shade(thread, 0.85f);
            mat = Material.SATIN;
        }
        put(i, x, y, c, mat);
    }

    private void metal(int i, int x, int y, float u, float v, int base) {
        // brushed along the length, a little darker at the edges of the profile
        float brush = MaterialMap.valueNoise(x * 8, y, 6, 97) * 0.12f;
        float profile = 0.75f + 0.35f * (float) Math.sin(v * Math.PI);
        put(i, x, y, shade(base, profile + brush - 0.06f), Material.METAL);
    }

    private void gem(int i, int x, int y, float u, float v, int base) {
        float facet = MaterialMap.valueNoise(x, y, 10, 113);
        int c = shade(base, 0.7f + 0.9f * facet);
        put(i, x, y, mix(c, 0xFFFFFFFF, facet > 0.85f ? 0.4f : 0), Material.GEM);
    }

    private void trim(int i, int x, int y, float u, float v, CharacterStyle style) {
        // piping and cuffs: the accent, deep and glossy, with a thin metal edge
        int c = shade(style.accentColor, 0.55f + 0.3f * (float) Math.sin(v * Math.PI));
        boolean edge = v < 0.1f || v > 0.9f;
        put(i, x, y, edge ? shade(style.metal, 0.9f) : c, edge ? Material.METAL : Material.LATEX);
    }

    private void put(int i, int x, int y, int c, Material m) {
        color[i] = 0xFF000000 | (c & 0xFFFFFF);
        material[i] = MaterialMap.detailed(m, x, y);
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    static int shade(int c, float f) {
        int r = Math.min(255, Math.max(0, (int) (((c >> 16) & 0xFF) * f)));
        int g = Math.min(255, Math.max(0, (int) (((c >> 8) & 0xFF) * f)));
        int b = Math.min(255, Math.max(0, (int) ((c & 0xFF) * f)));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
