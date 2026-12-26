package dev.gfx.world;

import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.lib.Color;

public final class ColorFx {
    private ColorFx() {
    }

    public static int color(ModeSetting style, ColorSetting first, ColorSetting second, float position, float time) {
        return switch (style.get()) {
            case "Rainbow" -> Color.hsv(fract(position + time * 0.15f), 0.65f, 1);
            case "Sakura" -> palette(SAKURA, position, time);
            case "Torii" -> palette(TORII, position, time);
            case "Matcha" -> palette(MATCHA, position, time);
            case "Russia" -> palette(RUSSIA, position, time);
            case "Gradient" -> {
                float t = (float) (0.5 + 0.5 * Math.sin((position + time * 0.25f) * Math.PI * 2));
                yield Color.lerp(Color.withAlpha(first.getColor(), 255), Color.withAlpha(second.getColor(), 255), t);
            }
            default -> Color.withAlpha(first.getColor(), 255);
        };
    }

    private static final int[] SAKURA = { 0xFFFFC1D6, 0xFFFF8FB8, 0xFFFFF0F5, 0xFFFFA6C9 };
    private static final int[] TORII = { 0xFFFF4A3D, 0xFFFFB347, 0xFFE8263B, 0xFFFF7A45 };
    private static final int[] MATCHA = { 0xFF9BD67A, 0xFFD8F0B0, 0xFF5FBF8F, 0xFFE8E2A0 };

    private static final int[] RUSSIA = { 0xFFFFFFFF, 0xFF1C4FD8, 0xFFE0231B };

    public static final java.util.List<String> STYLES = java.util.List.of("Russia", "Sakura", "Torii", "Matcha", "Static", "Gradient", "Rainbow");

    private static int palette(int[] colors, float position, float time) {
        float t = fract(position + time * 0.12f) * colors.length;
        int index = (int) t;
        float blend = t - index;
        blend = blend * blend * (3 - 2 * blend);
        return Color.lerp(colors[index % colors.length], colors[(index + 1) % colors.length], blend);
    }

    public static int withAlpha(int color, float alpha) {
        return Color.withAlpha(color, Math.clamp(alpha, 0, 1));
    }

    public static int shade(int color, float light) {
        int r = Math.clamp(Math.round(Color.red(color) * light), 0, 255);
        int g = Math.clamp(Math.round(Color.green(color) * light), 0, 255);
        int b = Math.clamp(Math.round(Color.blue(color) * light), 0, 255);
        return Color.rgba(r, g, b, Color.alpha(color));
    }

    private static float fract(float value) {
        return value - (float) Math.floor(value);
    }
}
