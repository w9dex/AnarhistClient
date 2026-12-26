package dev.lib;

public final class Color {
    public static final int WHITE = 0xFFFFFFFF;
    public static final int BLACK = 0xFF000000;
    public static final int TRANSPARENT = 0;

    private Color() {
    }

    public static int rgba(int r, int g, int b, int a) {
        return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    public static int rgb(int r, int g, int b) {
        return rgba(r, g, b, 255);
    }

    public static int rgba(float r, float g, float b, float a) {
        return rgba(Math.round(r * 255), Math.round(g * 255), Math.round(b * 255), Math.round(a * 255));
    }

    public static int alpha(int color) {
        return color >>> 24;
    }

    public static int red(int color) {
        return color >> 16 & 0xFF;
    }

    public static int green(int color) {
        return color >> 8 & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    public static int withAlpha(int color, int alpha) {
        return (clamp(alpha) << 24) | (color & 0xFFFFFF);
    }

    public static int withAlpha(int color, float alpha) {
        return withAlpha(color, Math.round(alpha * 255));
    }

    public static int multiplyAlpha(int color, float factor) {
        return withAlpha(color, Math.round(alpha(color) * factor));
    }

    public static int lerp(int from, int to, float delta) {
        delta = Math.clamp(delta, 0, 1);
        return rgba(
            Math.round(red(from) + (red(to) - red(from)) * delta),
            Math.round(green(from) + (green(to) - green(from)) * delta),
            Math.round(blue(from) + (blue(to) - blue(from)) * delta),
            Math.round(alpha(from) + (alpha(to) - alpha(from)) * delta)
        );
    }

    public static int hsv(float hue, float saturation, float brightness) {
        float h = (hue - (float) Math.floor(hue)) * 6;
        int sector = (int) h;
        float f = h - sector;
        float p = brightness * (1 - saturation);
        float q = brightness * (1 - saturation * f);
        float t = brightness * (1 - saturation * (1 - f));

        return switch (sector) {
            case 0 -> rgba(brightness, t, p, 1);
            case 1 -> rgba(q, brightness, p, 1);
            case 2 -> rgba(p, brightness, t, 1);
            case 3 -> rgba(p, q, brightness, 1);
            case 4 -> rgba(t, p, brightness, 1);
            default -> rgba(brightness, p, q, 1);
        };
    }

    public static float[] toHsv(int color) {
        float r = red(color) / 255f;
        float g = green(color) / 255f;
        float b = blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;

        float hue = 0;
        if (delta > 0) {
            if (max == r) hue = ((g - b) / delta) / 6;
            else if (max == g) hue = ((b - r) / delta + 2) / 6;
            else hue = ((r - g) / delta + 4) / 6;
            if (hue < 0) hue += 1;
        }

        return new float[] { hue, max == 0 ? 0 : delta / max, max };
    }

    public static int shiftHue(int color, float amount) {
        float[] hsv = toHsv(color);
        return withAlpha(hsv(hsv[0] + amount, hsv[1], hsv[2]), alpha(color));
    }

    private static int clamp(int value) {
        return Math.clamp(value, 0, 255);
    }
}
