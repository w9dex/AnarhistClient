package dev.ui.kit;

import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.Font;

public final class TextSwap {
    private static final float DURATION = 0.24f;

    private String current;
    private String previous = "";
    private float progress = 1;
    private int direction = 1;

    public TextSwap() {
    }

    public void backwards() {
        direction = -1;
    }

    public float progress() {
        return progress;
    }

    public void update(String text, float delta) {
        if (current == null) {
            current = text;
        } else if (!text.equals(current)) {
            previous = current;
            current = text;
            progress = 0;
        }
        progress = Math.min(1, progress + delta / DURATION);
        if (progress >= 1) direction = 1;
    }

    public void draw(Renderer2D r, Font font, float x, float y, float size, int color, float align) {
        if (current == null) return;
        if (progress >= 1 || previous.isEmpty()) {
            r.text(font, current, x - font.width(current, size) * align, y, size, color);
            return;
        }

        float t = Animation.easeOutCubic(progress);
        float travel = size * 0.75f * direction;
        r.text(font, previous, x - font.width(previous, size) * align, y - travel * t, size, Color.multiplyAlpha(color, 1 - t));
        float in = Animation.easeOutBack(progress);
        r.text(font, current, x - font.width(current, size) * align, y + travel * (1 - in), size, Color.multiplyAlpha(color, Animation.clamp01(t * 1.3f)));
    }

    public void draw(Renderer2D r, Font font, String text, float x, float y, float size, int color, float align, float delta) {
        update(text, delta);
        draw(r, font, x, y, size, color, align);
    }
}
