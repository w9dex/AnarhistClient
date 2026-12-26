package dev.ui.kit;

import dev.core.module.Category;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;

public final class Icons {
    public static final Icon SETTINGS = IconFont.FILL_SETTINGS;

    private Icons() {
    }

    public static Icon category(Category category) {
        return switch (category) {
            case COMBAT, LEGITBOT -> IconFont.FILL_SWORD;
            case RAGEBOT -> IconFont.HUD_GAUGE;
            case MOVEMENT -> IconFont.FILL_MOVEMENT;
            case RENDER -> IconFont.FILL_RENDER;
            case PLAYER -> IconFont.HUD_USER;
            case MISC -> IconFont.FILL_GRID;
        };
    }

    public static void logo(Renderer2D r, float x, float y, float width, int color) {
        r.icon(IconFont.LOGO, x, y, width * 24 / 23, color);
    }

    public static void grid(Renderer2D r, float x, float y, float size, int color) {
        r.icon(IconFont.FILL_GRID, x, y, size * 24 / 18f, color);
    }

    public static void chevron(Renderer2D r, float x, float y, float width, float flip, int color) {
        r.push();
        if (flip > 0) r.rotate(180 * flip, x, y);
        r.icon(IconFont.CHEVRON, x, y, width * 24 / 14, color);
        r.pop();
    }

    public static void check(Renderer2D r, float x, float y, float size, float progress, int color) {
        if (progress <= 0) return;
        float em = size * 6 / 7;
        if (progress >= 1) {
            r.icon(IconFont.CHECK, x, y, em, color);
            return;
        }
        float half = 7.7f / 24 * em;
        r.pushClip(x - half, y - em, half * 2 * progress, em * 2);
        r.icon(IconFont.CHECK, x, y, em, color);
        r.popClip();
    }

    public static void search(Renderer2D r, float x, float y, float radius, int color) {
        float unit = (radius + 0.7f) / 7;
        r.icon(IconFont.SEARCH, x + 1.6f * unit, y + 1.6f * unit, 24 * unit, color);
    }

    public static void plus(Renderer2D r, float x, float y, float size, int color) {
        r.icon(IconFont.PLUS, x, y, size * 24 / 14, color);
    }

    public static void minus(Renderer2D r, float x, float y, float size, int color) {
        r.icon(IconFont.MINUS, x, y, size * 24 / 14, color);
    }

    public static void cross(Renderer2D r, float x, float y, float size, int color) {
        r.icon(IconFont.CROSS, x, y, size * 24 / 14, color);
    }

    public static void arrow(Renderer2D r, float x, float y, float length, boolean left, int color) {
        r.push();
        if (left) r.rotate(180, x, y);
        r.icon(IconFont.ARROW, x, y, length * 24 / 16, color);
        r.pop();
    }

    public static void disk(Renderer2D r, float x, float y, float size, int color) {
        r.icon(IconFont.SAVE, x, y, size * 24 / 21.2f, color);
    }

    public static void folder(Renderer2D r, float x, float y, float size, int color) {
        r.icon(IconFont.FOLDER, x, y, size * 24 / 21.2f, color);
    }

    public static void cross(Renderer2D r, float x, float y, float size, float thickness, int color) {
        cross(r, x, y, size, color);
    }

    public static void plus(Renderer2D r, float x, float y, float size, float thickness, int color) {
        plus(r, x, y, size, color);
    }

    public static void search(Renderer2D r, float x, float y, float radius, float thickness, int color) {
        search(r, x, y, radius, color);
    }

    public static void check(Renderer2D r, float x, float y, float size, float progress, float thickness, int color) {
        check(r, x, y, size, progress, color);
    }

    public static void chevron(Renderer2D r, float x, float y, float width, float flip, float thickness, int color) {
        chevron(r, x, y, width, flip, color);
    }

    public static void arc(Renderer2D r, float x, float y, float radius, float start, float end, float thickness, int color) {
        if (Math.abs(end - start) < 0.5f) return;
        r.arc(x, y, radius, start, end, thickness, color);
    }
}
