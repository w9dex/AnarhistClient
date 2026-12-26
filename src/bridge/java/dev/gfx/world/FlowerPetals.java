package dev.gfx.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.mixin.render.SpriteContentsAccessor;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.util.ARGB;

import java.awt.Color;
import java.util.List;
import java.util.Map;

public final class FlowerPetals {
    private static final int NO_TINT = 0;
    private static final float DEFAULT_MIN_BRIGHTNESS = 0.3f;
    private static final float BRIGHTNESS_SPREAD = 0.12f;
    private static final float SATURATION_BOOST = 0.75f;
    private static final float BRIGHTNESS_BOOST = 0.15f;
    private static final int GLOW_LEVELS = 15;

    private record Style(int tint, float minBrightness) {
        static Style own() {
            return new Style(NO_TINT, DEFAULT_MIN_BRIGHTNESS);
        }

        static Style tinted(int tint) {
            return new Style(tint, DEFAULT_MIN_BRIGHTNESS);
        }
    }

    private static final Map<String, Style> STYLES = Map.ofEntries(
        Map.entry("block/dandelion", Style.own()),
        Map.entry("block/golden_dandelion", new Style(NO_TINT, 0.8f)),
        Map.entry("block/poppy", Style.own()),
        Map.entry("block/blue_orchid", Style.own()),
        Map.entry("block/allium", Style.own()),
        Map.entry("block/azure_bluet", Style.tinted(0xCFE6FF)),
        Map.entry("block/red_tulip", Style.own()),
        Map.entry("block/orange_tulip", Style.own()),
        Map.entry("block/white_tulip", Style.tinted(0xD8F4FF)),
        Map.entry("block/pink_tulip", Style.own()),
        Map.entry("block/oxeye_daisy", Style.own()),
        Map.entry("block/cornflower", Style.own()),
        Map.entry("block/lily_of_the_valley", Style.tinted(0xBFFFE8)),
        Map.entry("block/wither_rose", new Style(0x7A3CFF, 0)),
        Map.entry("block/torchflower", Style.own()),
        Map.entry("block/pitcher_crop_top_stage_4", Style.own()),
        Map.entry("block/pitcher_crop_bottom_stage_4", Style.own()),
        Map.entry("block/open_eyeblossom", Style.own()),
        Map.entry("block/cactus_flower", Style.own()),
        Map.entry("block/pink_petals", Style.own()),
        Map.entry("block/wildflowers", Style.own()),
        Map.entry("block/spore_blossom", Style.own()),
        Map.entry("block/flowering_azalea_leaves", Style.own()),
        Map.entry("block/flowering_azalea_top", Style.own()),
        Map.entry("block/flowering_azalea_side", Style.own()),
        Map.entry("block/potted_flowering_azalea_bush_top", Style.own()),
        Map.entry("block/potted_flowering_azalea_bush_side", Style.own()),
        Map.entry("block/sunflower_front", Style.own()),
        Map.entry("block/lilac_top", Style.own()),
        Map.entry("block/lilac_bottom", Style.own()),
        Map.entry("block/rose_bush_top", Style.own()),
        Map.entry("block/rose_bush_bottom", Style.own()),
        Map.entry("block/peony_top", Style.own()),
        Map.entry("block/peony_bottom", Style.own()),
        Map.entry("block/chorus_flower", Style.own())
    );

    private static volatile boolean painted;

    private FlowerPetals() {
    }

    public static boolean isPainted() {
        return painted;
    }

    public static void onBlockAtlasStitch(List<SpriteContents> sprites, boolean wanted) {
        painted = wanted;
        if (!wanted) return;
        for (SpriteContents sprite : sprites) {
            if (!sprite.name().getNamespace().equals("minecraft")) continue;
            Style style = STYLES.get(sprite.name().getPath());
            if (style != null) paint(((SpriteContentsAccessor) sprite).ruhtles$originalImage(), style);
        }
    }

    private static void paint(NativeImage image, Style style) {
        float[] hsb = new float[3];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixel(x, y);
                if (ARGB.alpha(pixel) < 128) continue;
                image.setPixel(x, y, paintPixel(pixel, style, hsb));
            }
        }
    }

    private static int paintPixel(int pixel, Style style, float[] hsb) {
        int r = ARGB.red(pixel), g = ARGB.green(pixel), b = ARGB.blue(pixel);
        Color.RGBtoHSB(r, g, b, hsb);
        float petal = petalWeight(hsb, style.minBrightness);
        int level = Math.round(petal * GLOW_LEVELS);
        if (level == 0) return pixel;
        int rgb = style.tint == NO_TINT ? pixel : tint(r, g, b, hsb[2], style.tint, petal);
        Color.RGBtoHSB(ARGB.red(rgb), ARGB.green(rgb), ARGB.blue(rgb), hsb);
        float saturation = Math.min(hsb[1] * (1 + SATURATION_BOOST * petal), 1);
        float brightness = Math.min(hsb[2] * (1 + BRIGHTNESS_BOOST * petal), 1);
        return ARGB.color(255 - level, Color.HSBtoRGB(hsb[0], saturation, brightness));
    }

    private static float petalWeight(float[] hsb, float minBrightness) {
        float degrees = hsb[0] * 360;
        float green = smoothstep(0.06f, 0.16f, hsb[1]) * smoothstep(55, 80, degrees) * (1 - smoothstep(160, 185, degrees));
        float lit = minBrightness <= 0 ? 1 : smoothstep(minBrightness - BRIGHTNESS_SPREAD, minBrightness + BRIGHTNESS_SPREAD, hsb[2]);
        return (1 - green) * lit;
    }

    private static int tint(int r, int g, int b, float brightness, int tint, float petal) {
        float shade = (0.35f + 0.65f * brightness) * 1.1f;
        return ARGB.color(255,
            mixChannel(r, ARGB.red(tint) * shade, petal),
            mixChannel(g, ARGB.green(tint) * shade, petal),
            mixChannel(b, ARGB.blue(tint) * shade, petal));
    }

    private static int mixChannel(int from, float to, float amount) {
        return Math.clamp(Math.round(from + (Math.min(to, 255) - from) * amount), 0, 255);
    }

    private static float smoothstep(float from, float to, float value) {
        float t = Math.clamp((value - from) / (to - from), 0f, 1f);
        return t * t * (3 - 2 * t);
    }
}
