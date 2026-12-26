package dev.ui.kit;

import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;

public final class SantaHat {
    public static final int CLOTH = 0xFFD8262E;

    private final Spring swing = new Spring(0);
    private float lastX = Float.NaN;
    private float lastY = Float.NaN;
    private float phase = (float) Math.random() * 6.283f;
    private float time;

    public void draw(Renderer2D r, float brimX, float brimY, float width, float rotation, float delta, float alpha) {
        if (alpha <= 0.01f || width <= 0.5f) return;
        time += delta;
        float size = width / 0.8f;
        if (!Float.isNaN(lastX) && delta > 0) {
            float moveX = brimX - lastX;
            float moveY = brimY - lastY;
            swing.kick(Math.clamp(-moveX / size * 26 + Math.abs(moveY) / size * 8, -14, 14));
        }
        lastX = brimX;
        lastY = brimY;
        float idle = (float) Math.sin(time * 1.6f + phase) * 0.12f + (float) Math.sin(time * 0.7f + phase * 2) * 0.06f;
        float sway = swing.update(0, delta, 90, 6) + idle;

        float radians = (float) Math.toRadians(rotation);
        float down = size * 0.405f;
        float centerX = brimX + (float) Math.sin(radians) * down;
        float centerY = brimY - (float) Math.cos(radians) * down;
        r.shadow(brimX - width * 0.42f, brimY - width * 0.05f, width * 0.84f, width * 0.1f, width * 0.05f, width * 0.12f, Color.withAlpha(0xFF000000, 0.28f * alpha));
        r.santaHat(centerX, centerY, size, rotation, Math.clamp(sway, -0.9f, 0.9f), Color.withAlpha(CLOTH, alpha));
    }
}
