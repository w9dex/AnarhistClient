package dev.ui.hud;

import dev.ui.kit.Theme;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.gfx.canvas.font.Font;
import net.minecraft.resources.Identifier;

public final class HudStyle {
    public static final float RADIUS = 8;
    static final float HEADER_HEIGHT = 25;
    static final float ROW_HEIGHT = 18;
    static final float BODY_PADDING = 4;
    static final float PANEL_WIDTH = 135;
    static final float PADDING = 8;

    public static final float ICON = 12;

    public static final float TITLE_SIZE = 11;
    public static final float ROW_SIZE = 9;
    public static final float BAR_SIZE = 10;

    public static final int HEADER = 0xFF000000;
    public static final int PANEL = 0xFF09090A;
    public static final int BODY = 0xFF0A0A0B;
    public static final int DIM = 0x8CFFFFFF;
    public static final int WHITE = 0xFFFFFFFF;

    public static final Icon KEYBOARD = IconFont.LUM_KEYBINDS;
    public static final Icon FLASK = IconFont.LUM_FLASK;
    public static final Icon COOLDOWN = IconFont.LUM_REFRESH;
    public static final Icon USER = IconFont.LUM_USER;
    public static final Icon WIFI = IconFont.LUM_CLOUD;
    public static final Icon GAUGE = IconFont.LUM_GAUGE;
    public static final Icon BOLT = IconFont.LUM_GAUGE;
    public static final Icon STOPWATCH = IconFont.LUM_CAST;
    public static final Icon GLOBE = IconFont.LUM_GLOBE;
    public static final Icon TARGET = IconFont.LUM_TARGET;
    public static final Icon CHECK = IconFont.LUM_CHECK;
    public static final Icon CROSS = IconFont.LUM_CROSS;
    public static final Identifier PLAY = Theme.texture("hud/play");
    public static final Identifier WAVE = Theme.texture("hud/wave");
    public static final Identifier COVER = Theme.texture("hud/cover");
    public static final Identifier ICON_ARMOR = Theme.texture("hud/icon_armor");
    public static final Identifier ICON_TOTEM = Theme.texture("hud/icon_totem");
    public static final Identifier ICON_HEART = Theme.texture("hud/icon_heart");
    public static final Identifier ICON_SHIELD = Theme.texture("hud/icon_shield");

    public static void glyph(Renderer2D r, Identifier texture, float centerX, float centerY, float size, int color) {
        r.texture(texture, centerX - size / 2, centerY - size / 2, size, size, 0, 0, 1, 1, 0, color, true);
    }

    private HudStyle() {
    }

    public static void icon(Renderer2D r, Icon icon, float centerX, float centerY, float size, int color) {
        r.icon(icon, centerX, centerY, size, Theme.icon(color));
    }

    static int edge() {
        return dev.lib.Color.lerp(0xFF1C1C1F, Theme.icon(WHITE), 0.1f);
    }


    public static void pillow(Renderer2D r, float x, float y, float width, float height, float radius, int base, int light, boolean pressed) {
        if (width < 1 || height < 1) return;
        int dark = dev.lib.Color.lerp(base, 0xFF000000, pressed ? 0.55f : 0.45f);
        int rim = dev.lib.Color.lerp(light, 0xFFFFFFFF, pressed ? 0.05f : 0.25f);
        if (pressed) {
            r.rect(x, y, width, height, radius, dev.lib.Color.multiplyAlpha(rim, 0.55f));
            r.rect(x, y, width, height - 1, radius, dark);
        } else {
            r.rect(x, y, width, height, radius, rim);
            r.rect(x, y + 1, width, height - 1, radius, dark);
        }
        int steps = 9;
        float depth = Math.min(width, height) * (pressed ? 0.3f : 0.36f);
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            float inset = depth * t;
            float top = pressed ? 1.5f + inset * 1.25f : 1 + inset * 0.55f;
            float bottom = pressed ? inset * 0.6f : 1 + inset * 1.3f;
            float w = width - inset * 2;
            float h = height - top - bottom;
            if (w <= 0 || h <= 0) break;
            int color = dev.lib.Color.lerp(base, light, t);
            r.rect(x + inset, y + top, w, h, Math.max(0, radius - inset), dev.lib.Color.withAlpha(color, (pressed ? 0.22f : 0.3f)));
        }
    }




    public static void text(Renderer2D r, Font font, String text, float x, float centerY, float size, int color) {
        r.text(font, text, x, Theme.textY(font, size, centerY), size, color);
    }
}
