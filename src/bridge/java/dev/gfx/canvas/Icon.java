package dev.gfx.canvas;

import dev.gfx.canvas.font.Font;

public final class Icon {
    private final int codepoint;
    private final String text;
    private float centerX = Float.NaN;
    private float centerY;

    public Icon(int codepoint) {
        this.codepoint = codepoint;
        this.text = Character.toString(codepoint);
    }

    public int codepoint() {
        return codepoint;
    }

    String text() {
        return text;
    }

    float centerX(Font font) {
        measure(font);
        return centerX;
    }

    float centerY(Font font) {
        measure(font);
        return centerY;
    }

    private void measure(Font font) {
        if (!Float.isNaN(centerX)) return;
        float[] b = font.bounds(codepoint);
        centerY = (b[1] + b[3]) / 2;
        centerX = (b[0] + b[2]) / 2;
    }
}
