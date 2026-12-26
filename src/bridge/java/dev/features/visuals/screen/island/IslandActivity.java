package dev.features.visuals.screen.island;

import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Something the island shows: its compact sides, its view in the split's detached capsule and its
 * expanded regions. Everything is laid out in the phone's points, centred on the origin of each slot.
 */
public interface IslandActivity {
    /** How a layer looks at this moment of its crossfade. */
    record Look(float alpha, float blur, float scale) {
        public static final Look SHARP = new Look(1, 0, 1);

        public int fade(int color) {
            return Color.withAlpha(color, Color.alpha(color) / 255f * alpha);
        }

        /** A text softness that reads like a blur of {@code blur} points at this size. */
        public float softness(float size) {
            return Math.clamp(blur / Math.max(size, 1) * 0.55f, 0, 0.45f);
        }
    }

    /** One expanded region: its rest centre inside the expanded island (0, 0 its top left) and how it draws. */
    record Region(float x, float y, Drawer drawer) {
    }

    interface Drawer {
        void draw(Renderer2D r, Look look);
    }

    String id();

    float leadingWidth();

    float trailingWidth();

    void leading(Renderer2D r, Look look);

    void trailing(Renderer2D r, Look look);

    /** The view inside the split's detached capsule (62 x 37 points). */
    default void bubble(Renderer2D r, Look look) {
        float gap = 6;
        float total = leadingWidth() + gap + trailingWidth();
        float scale = Math.min(1, 50 / Math.max(total, 1));
        r.push();
        r.scale(scale, scale);
        r.push();
        r.translate(-total / 2 + leadingWidth() / 2, 0);
        leading(r, look);
        r.pop();
        r.push();
        r.translate(total / 2 - trailingWidth() / 2, 0);
        trailing(r, look);
        r.pop();
        r.pop();
    }

    /** The expanded island's height, between 84 and 180 points. */
    float expandedHeight();

    List<Region> expanded(float width, float height);

    /** Draws text with its left edge at x, centred on y. */
    static void text(Renderer2D r, dev.gfx.canvas.font.Font font, String text, float x, float y, float size, int color, Look look) {
        r.text(font, text, x, dev.ui.kit.Theme.textY(font, size, y), size, look.fade(color), 0, look.softness(size));
    }

    /** A rounded rectangle that blurs with the layer. */
    static void rect(Renderer2D r, float x, float y, float w, float h, float radius, int color, Look look) {
        if (look.blur > 0.3f) r.shadow(x, y, w, h, radius, look.blur * 0.8f, look.fade(color));
        else r.rect(x, y, w, h, radius, look.fade(color));
    }

    /** A picture that blurs with the layer: a few faint offset copies stand in for the blur. */
    static void image(Renderer2D r, Identifier id, float x, float y, float w, float h, float u0, float v0, float u1, float v1, float radius, Look look, boolean smooth) {
        if (look.blur < 0.6f) {
            r.texture(id, x, y, w, h, u0, v0, u1, v1, radius, look.fade(0xFFFFFFFF), smooth);
            return;
        }
        float d = look.blur * 0.45f;
        int copy = Color.withAlpha(0xFFFFFFFF, look.alpha * 0.3f);
        r.texture(id, x - d, y, w, h, u0, v0, u1, v1, radius, copy, smooth);
        r.texture(id, x + d, y, w, h, u0, v0, u1, v1, radius, copy, smooth);
        r.texture(id, x, y - d, w, h, u0, v0, u1, v1, radius, copy, smooth);
        r.texture(id, x, y + d, w, h, u0, v0, u1, v1, radius, copy, smooth);
    }
}
