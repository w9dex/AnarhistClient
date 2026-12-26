package dev.features.characters.style;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.SplittableRandom;

/**
 * The look one character gets in the Ruthless style: a concept (dark glamour, fetish fashion, luxury anime), its
 * palette, the materials of its clothes, the gear worn over them and how it moves.
 * <p>
 * Only the clothes change: the face, the hair and the skin keep their colors, and the gear is worn over what the
 * character already wears, so it never shows more of the body than the original model does.
 * <p>
 * Every character gets its own profile, picked from its id so it is the same on every machine; a {@code style.json}
 * in the pack (written by tools/characters/style.py on the server) overrides any field.
 */
public final class CharacterStyle {
    /** What a surface is made of, how the material shader lights it. */
    public enum Material {
        //                smooth metal  aniso  coat
        MATTE(0.15f, 0, 0, 0),
        LEATHER(0.55f, 0, 0, 0.12f),
        LATEX(0.93f, 0, 0, 1),
        WET(0.97f, 0, 0, 0.85f),
        SATIN(0.72f, 0, 1, 0.1f),
        METAL(0.88f, 1, 0, 0.2f),
        GEM(0.98f, 0.35f, 0, 1);

        public final float smooth, metal, aniso, coat;

        Material(float smooth, float metal, float aniso, float coat) {
            this.smooth = smooth;
            this.metal = metal;
            this.aniso = aniso;
            this.coat = coat;
        }

        /** The texel of the material map: smoothness, metalness, anisotropy, clear coat. */
        public int packed() {
            return MaterialMap.pack(smooth, metal, aniso, coat);
        }
    }

    /** A concept: a name, the materials of the main and the accent cloth, the palettes and what gear it favors. */
    public record Concept(String name, Material cloth, Material accent, int[][] palettes, int metal,
                          float corset, float harness, float boots, float gloves, float spikes, float chains,
                          float sway, float stride, float poise) {
    }

    // palettes: deep (shadows), base (the main cloth), accent, trim (light details)
    private static final int[][] NOIR = {
        {0xFF050507, 0xFF121216, 0xFFB0101E, 0xFFE8E2E6},
        {0xFF040406, 0xFF101014, 0xFF8E0A3A, 0xFFD9CFD6},
        {0xFF060507, 0xFF15121A, 0xFFC41630, 0xFF9A9AA6},
    };
    private static final int[][] CRIMSON = {
        {0xFF140204, 0xFF4A0710, 0xFF0E0E10, 0xFFE0B87A},
        {0xFF120305, 0xFF6B0A16, 0xFF141012, 0xFFC9C3BE},
        {0xFF100204, 0xFF8A0F1E, 0xFF1A0B10, 0xFFE6D3A8},
    };
    private static final int[][] BORDEAUX = {
        {0xFF0E0306, 0xFF3D0A16, 0xFFD4AF6A, 0xFFF0E4CC},
        {0xFF0C0205, 0xFF4F0D1F, 0xFF0D0B0C, 0xFFE2C78E},
        {0xFF0A0306, 0xFF33081A, 0xFF7A1430, 0xFFE9D9B0},
    };
    private static final int[][] VIOLET = {
        {0xFF07030C, 0xFF1C0B2E, 0xFF7B2CBF, 0xFFD8C8F0},
        {0xFF06030A, 0xFF120818, 0xFF9D2BD0, 0xFFC0C0D0},
        {0xFF08040E, 0xFF2A0F45, 0xFFC0186A, 0xFFE6D6F2},
    };
    private static final int[][] OBSIDIAN = {
        {0xFF030304, 0xFF0B0B0E, 0xFF2A2A33, 0xFFE4E6EE},
        {0xFF030304, 0xFF0D0C10, 0xFF5A0B1C, 0xFFDDE0EA},
        {0xFF030305, 0xFF0A0A10, 0xFF3B1A5C, 0xFFE8EAF2},
    };
    private static final int[][] ROSE = {
        {0xFF0D0204, 0xFF26060C, 0xFFD01A3A, 0xFFF2C6CF},
        {0xFF0B0305, 0xFF1A0A0E, 0xFFE0304E, 0xFFE8B4A0},
        {0xFF0C0205, 0xFF380915, 0xFFF04C6A, 0xFFF5DCC8},
    };
    private static final int[][] AMETHYST = {
        {0xFF0A0510, 0xFF3A1A5E, 0xFF120A18, 0xFFE4D2F4},
        {0xFF08040D, 0xFF4B2475, 0xFF8A1F4A, 0xFFD6CAE8},
        {0xFF090510, 0xFF2D1250, 0xFFB78CE0, 0xFFF0E6FA},
    };
    private static final int[][] GARNET = {
        {0xFF0E0103, 0xFF5E0614, 0xFFE2B455, 0xFFF6E2B8},
        {0xFF0C0103, 0xFF730A1A, 0xFF0F0A0B, 0xFFE8C77A},
        {0xFF0D0204, 0xFF4C0410, 0xFFC08A3A, 0xFFF2D9A6},
    };

    private static final int SILVER = 0xFFD8DCE4, GOLD = 0xFFE6BE6A, GUNMETAL = 0xFF5A5E68, ROSE_GOLD = 0xFFE8A898,
        CHROME = 0xFFF0F2F8, BLACK_GOLD = 0xFFB08A48;

    public static final Concept[] CONCEPTS = {
        //                          cloth           accent           palettes  metal      corset harn  boots glove spike chain  sway stride poise
        new Concept("Noir Latex", Material.LATEX, Material.LEATHER, NOIR, SILVER, 0.85f, 0.55f, 0.95f, 0.8f, 0.15f, 0.6f, 0.9f, 0.85f, 0.9f),
        new Concept("Crimson Leather", Material.LEATHER, Material.LATEX, CRIMSON, GUNMETAL, 0.7f, 0.75f, 0.95f, 0.75f, 0.55f, 0.5f, 0.7f, 1.0f, 0.75f),
        new Concept("Bordeaux Couture", Material.SATIN, Material.LEATHER, BORDEAUX, GOLD, 0.95f, 0.2f, 0.8f, 0.85f, 0.0f, 0.75f, 0.85f, 0.75f, 1.0f),
        new Concept("Violet Venom", Material.WET, Material.LATEX, VIOLET, SILVER, 0.75f, 0.6f, 0.9f, 0.85f, 0.25f, 0.55f, 0.95f, 0.85f, 0.85f),
        new Concept("Obsidian Chrome", Material.LATEX, Material.METAL, OBSIDIAN, CHROME, 0.6f, 0.85f, 1.0f, 0.9f, 0.6f, 0.8f, 0.6f, 0.95f, 0.8f),
        new Concept("Velvet Widow", Material.SATIN, Material.LATEX, NOIR, ROSE_GOLD, 0.9f, 0.3f, 0.85f, 0.95f, 0.0f, 0.7f, 0.8f, 0.7f, 1.0f),
        new Concept("Blood Rose", Material.LEATHER, Material.SATIN, ROSE, GOLD, 0.8f, 0.4f, 0.9f, 0.7f, 0.1f, 0.65f, 0.9f, 0.8f, 0.9f),
        new Concept("Midnight Dominion", Material.LEATHER, Material.LATEX, VIOLET, GUNMETAL, 0.65f, 0.9f, 1.0f, 0.95f, 0.7f, 0.6f, 0.55f, 1.0f, 0.7f),
        new Concept("Garnet Gloss", Material.WET, Material.SATIN, GARNET, GOLD, 0.8f, 0.35f, 0.9f, 0.8f, 0.05f, 0.85f, 1.0f, 0.8f, 0.95f),
        new Concept("Amethyst Silk", Material.SATIN, Material.WET, AMETHYST, SILVER, 0.85f, 0.25f, 0.8f, 0.9f, 0.0f, 0.7f, 0.85f, 0.7f, 1.0f),
        new Concept("Onyx Empress", Material.LATEX, Material.SATIN, OBSIDIAN, BLACK_GOLD, 0.9f, 0.45f, 0.95f, 0.9f, 0.2f, 0.9f, 0.75f, 0.8f, 1.0f),
        new Concept("Scarlet Steel", Material.LEATHER, Material.METAL, CRIMSON, CHROME, 0.55f, 0.95f, 1.0f, 0.8f, 0.9f, 0.7f, 0.6f, 1.0f, 0.75f),
    };

    public enum Corset { NONE, CINCHER, UNDERBUST, LACED }
    public enum Boots { NONE, ANKLE, KNEE, THIGH }
    public enum Gloves { NONE, WRIST, ELBOW, OPERA }
    public enum Choker { NONE, BAND, O_RING, SPIKED, CHAIN }
    public enum Harness { NONE, SUSPENDERS, CROSS, BELTS }

    public final String concept;
    public final Material cloth, accent;
    /** Colors, ARGB: deep, base, accent, trim, metal. */
    public final int deep, base, accentColor, trim, metal;
    public final Corset corset;
    public final Boots boots;
    public final boolean heels;
    public final Gloves gloves;
    public final Choker choker;
    public final Harness harness;
    /** Belts around the hips (0 to 3), bracelets per wrist (0 to 3), whether there are studs or spikes on the gear. */
    public final int belts, bracelets;
    public final boolean spikes;
    /** Chains hanging from the belts, and a pendant on the choker. */
    public final int chains;
    public final boolean pendant;
    /** How it moves, around 1: the hips swinging in the walk, the length of the step, how upright and proud it stands. */
    public final float sway, stride, poise;
    /** How much each idle pose is liked, by {@link Pose}. */
    public final float[] poses;
    /** A number of its own for small differences (the tilt of the head, the rhythm of the idle). */
    public final float quirk;
    /** False for characters that may look young: they only get the plain fashion, see the constructor. */
    public final boolean mature;

    /** The idle poses of the style, on top of the plain ones of the animator. */
    public enum Pose { HAND_ON_HIP, ARMS_CROSSED, CONTRAPPOSTO, HAIR_TOUCH, OVER_SHOULDER, BOTH_HIPS }

    private CharacterStyle(String id, @Nullable JsonObject json, boolean youthful) {
        long seed = 1469598103934665603L;
        for (int i = 0; i < id.length(); i++) seed = (seed ^ id.charAt(i)) * 1099511628211L;
        SplittableRandom r = new SplittableRandom(seed);
        Concept c = CONCEPTS[r.nextInt(CONCEPTS.length)];
        String conceptName = str(json, "concept", null);
        if (conceptName != null) {
            for (Concept k : CONCEPTS) if (k.name().equalsIgnoreCase(conceptName)) c = k;
        }
        concept = c.name();
        int paletteIndex = r.nextInt(c.palettes().length);
        // the server can pick the palette, so the outfits of one character share it
        int fromServer = (int) num(json, "palette", -1);
        if (fromServer >= 0) paletteIndex = fromServer % c.palettes().length;
        int[] palette = c.palettes()[paletteIndex];
        cloth = material(json, "cloth", c.cloth());
        accent = material(json, "accent", c.accent());
        deep = color(json, "deep", palette[0]);
        base = color(json, "base", palette[1]);
        accentColor = color(json, "accentColor", palette[2]);
        trim = color(json, "trim", palette[3]);
        metal = color(json, "metal", c.metal());

        // a budget of two to four big pieces, picked by how much the concept likes each, so characters differ in
        // what they wear and not only in color
        float[] want = {c.corset(), c.boots(), c.gloves(), c.harness()};
        float[] score = new float[4];
        for (int i = 0; i < 4; i++) score[i] = want[i] * (0.35f + r.nextFloat());
        int budget = 2 + r.nextInt(3);
        boolean[] take = new boolean[4];
        for (int k = 0; k < budget; k++) {
            int best = -1;
            for (int i = 0; i < 4; i++) if (!take[i] && want[i] > 0.05f && (best < 0 || score[i] > score[best])) best = i;
            if (best >= 0) take[best] = true;
        }
        Corset corsetPick = take[0] ? pick(r, Corset.CINCHER, Corset.UNDERBUST, Corset.LACED) : Corset.NONE;
        float bootRoll = r.nextFloat();
        Boots bootsPick = take[1] ? (bootRoll < 0.4f ? Boots.THIGH : bootRoll < 0.8f ? Boots.KNEE : Boots.ANKLE) : Boots.NONE;
        boolean heelsPick = bootsPick != Boots.NONE && r.nextFloat() < 0.8f;
        float gloveRoll = r.nextFloat();
        Gloves glovesPick = take[2] ? (gloveRoll < 0.35f ? Gloves.OPERA : gloveRoll < 0.7f ? Gloves.ELBOW : Gloves.WRIST) : Gloves.NONE;
        boolean spikesPick = r.nextFloat() < c.spikes();
        Choker chokerPick = spikesPick && r.nextFloat() < 0.6f ? Choker.SPIKED : pick(r, Choker.BAND, Choker.O_RING, Choker.CHAIN, Choker.BAND, Choker.O_RING);
        Harness harnessPick = take[3] ? pick(r, Harness.SUSPENDERS, Harness.CROSS, Harness.BELTS) : Harness.NONE;
        int beltsPick = corsetPick == Corset.NONE ? 1 + r.nextInt(2) : r.nextInt(2);
        int braceletsPick = r.nextInt(4);
        int chainsPick = r.nextFloat() < c.chains() * 0.7f ? 1 + r.nextInt(2) : 0;
        boolean pendantPick = chokerPick != Choker.SPIKED && r.nextFloat() < 0.6f;

        // characters that may look young (a big head for the body, see Gear.Body#youthful, or the server says so)
        // keep only the plain fashion: the palette, the materials, flat boots, gloves, a belt and a pendant; no
        // corsets, harnesses, collars, heels, hip swing or posing
        mature = !"false".equals(str(json, "mature", "true")) && !youthful;
        if (!mature) {
            corsetPick = Corset.NONE;
            harnessPick = Harness.NONE;
            heelsPick = false;
            spikesPick = false;
            chokerPick = Choker.NONE;
            pendantPick = true;
            chainsPick = 0;
            beltsPick = Math.min(1, beltsPick);
            if (bootsPick == Boots.THIGH) bootsPick = Boots.KNEE;
            if (glovesPick == Gloves.OPERA) glovesPick = Gloves.WRIST;
        }
        corset = corsetPick;
        boots = bootsPick;
        heels = heelsPick;
        gloves = glovesPick;
        spikes = spikesPick;
        choker = chokerPick;
        harness = harnessPick;
        belts = beltsPick;
        bracelets = braceletsPick;
        chains = chainsPick;
        pendant = pendantPick;

        float swayRoll = 0.85f + 0.3f * r.nextFloat();
        sway = mature ? num(json, "sway", c.sway() * swayRoll) : 0;
        stride = num(json, "stride", c.stride() * (0.9f + 0.2f * r.nextFloat()));
        poise = num(json, "poise", c.poise() * (0.85f + 0.3f * r.nextFloat()));
        poses = new float[Pose.values().length];
        for (int i = 0; i < poses.length; i++) poses[i] = 0.2f + r.nextFloat();
        // each character has one pose it likes best
        poses[r.nextInt(poses.length)] += 1.5f;
        if (!mature) {
            poses[Pose.HAIR_TOUCH.ordinal()] = 0;
            poses[Pose.OVER_SHOULDER.ordinal()] = 0;
            poses[Pose.HAND_ON_HIP.ordinal()] = 0;
        }
        quirk = r.nextFloat();
    }

    @SafeVarargs
    private static <T> T pick(SplittableRandom r, T... options) {
        return options[r.nextInt(options.length)];
    }

    /**
     * The profile of a character, from its id and the {@code style.json} of its pack (may be null);
     * {@code youthful} when its proportions could be those of a young character.
     */
    public static CharacterStyle of(String id, @Nullable String styleJson, boolean youthful) {
        JsonObject json = null;
        if (styleJson != null) {
            try {
                JsonElement e = JsonParser.parseString(styleJson);
                if (e.isJsonObject()) json = e.getAsJsonObject();
            } catch (RuntimeException ignored) {
                // a broken file leaves the profile from the id
            }
        }
        return new CharacterStyle(id, json, youthful);
    }

    /** Whether the server turned the style off for this pack (it failed the checks of tools/characters/style.py). */
    public static boolean isOff(@Nullable String styleJson) {
        if (styleJson == null) return false;
        try {
            JsonElement e = JsonParser.parseString(styleJson);
            return e.isJsonObject() && e.getAsJsonObject().has("off") && e.getAsJsonObject().get("off").getAsBoolean();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static @Nullable String str(@Nullable JsonObject json, String key, @Nullable String fallback) {
        if (json == null || !json.has(key)) return fallback;
        try {
            return json.get(key).getAsString();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static float num(@Nullable JsonObject json, String key, float fallback) {
        if (json == null || !json.has(key)) return fallback;
        try {
            return json.get(key).getAsFloat();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static int color(@Nullable JsonObject json, String key, int fallback) {
        String s = str(json, key, null);
        if (s == null) return fallback;
        try {
            return 0xFF000000 | Integer.parseInt(s.replace("#", ""), 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static Material material(@Nullable JsonObject json, String key, Material fallback) {
        String s = str(json, key, null);
        if (s == null) return fallback;
        try {
            return Material.valueOf(s.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    @Override
    public String toString() {
        return concept + " " + cloth + "/" + accent + " corset=" + corset + " boots=" + boots + (heels ? "+heels" : "") + " gloves=" + gloves
            + " choker=" + choker + " harness=" + harness + " belts=" + belts + " bracelets=" + bracelets + " chains=" + chains
            + (spikes ? " spikes" : "") + (pendant ? " pendant" : "") + (mature ? "" : " (plain: may look young)");
    }
}
