package dev.ui.kit;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.function.IntPredicate;

public final class TextField {
    private final String placeholder;
    private final int maxLength;
    private final IntPredicate allowed;
    private final Animation focus = new Animation(0);
    private final Animation hover = new Animation(0);
    private final Spring typed = new Spring(0);
    private final Animation filled = new Animation(0);
    private final Animation caret = new Animation(-1);
    private final Animation ghostFade = new Animation(0);
    private String ghost = "";

    public String text = "";
    public boolean focused;
    /** Draws the 1px border around the field; off for fill-only panels. */
    public boolean outlined = true;
    private float x;
    private float y;
    private float width;
    private float height;

    public TextField(String placeholder, int maxLength, IntPredicate allowed) {
        this.placeholder = placeholder;
        this.maxLength = maxLength;
        this.allowed = allowed;
    }

    public void render(GuiContext context, Renderer2D r, float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;

        float focused = context.animate(focus, this.focused ? 1 : 0, 1.2f);
        float hovered = context.animate(hover, context.isHovered(x, y, width, height) ? 1 : 0, 1.2f);
        float bump = context.spring(typed, 0, 700, 18);

        if (focused > 0.01f) r.shadow(x, y, width, height, 8, 6, Color.multiplyAlpha(context.theme.accent, 0.08f * focused));
        r.rect(x, y, width, height, 8, Color.lerp(Theme.FIELD, 0x14FFFFFF, Math.max(hovered * 0.6f, focused)));
        if (outlined) r.outline(x, y, width, height, 8, 1, Color.lerp(Theme.FIELD_BORDER, Color.multiplyAlpha(context.theme.accent, 0.35f), focused));

        float textX = x + 11;
        float centerY = y + height / 2;
        float available = width - 22;

        r.pushClip(x + 4, y, width - 8, height);
        float full = context.animate(filled, text.isEmpty() ? 0 : 1, 1.6f);
        if (full < 0.999f) {
            r.text(Theme.REGULAR, Lang.tr(placeholder), textX + focused * 2 + full * 10, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY),
                Theme.LABEL_SIZE, Color.multiplyAlpha(Theme.MUTED, (1 - focused * 0.4f) * (1 - full)));
        }
        if (!text.isEmpty()) {
            String shown = text;
            while (shown.length() > 1 && Theme.MEDIUM.width(shown, Theme.LABEL_SIZE) > available) {
                shown = shown.substring(shown.offsetByCodePoints(0, 1));
            }
            r.text(Theme.MEDIUM, shown, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY) - bump, Theme.LABEL_SIZE, Theme.TEXT);
            textX += Theme.MEDIUM.width(shown, Theme.LABEL_SIZE) + 1;
        }

        float gone = context.animate(ghostFade, 0, 1.6f);
        if (gone > 0.01f && !ghost.isEmpty()) {
            r.text(Theme.MEDIUM, ghost, textX - 1, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY) + (1 - gone) * 5, Theme.LABEL_SIZE, Color.multiplyAlpha(Theme.TEXT, gone * 0.7f));
        }

        if (caret.get() < 0) caret.set(textX - x);
        float caretX = x + context.animate(caret, textX - x, 3);
        if (focused > 0.01f) {
            float blink = this.focused ? (float) (0.5 + 0.5 * Math.cos(context.time * 7)) : 1;
            r.rect(caretX, centerY - 6 * focused, 1, 12 * focused, 0.5f, Color.multiplyAlpha(context.theme.accent, blink * focused));
        }
        r.popClip();
    }

    public boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public float[] bounds() {
        return new float[] { x, y, width, height };
    }

    public boolean charTyped(int codepoint) {
        if (!focused) return false;
        if (allowed.test(codepoint) && text.codePointCount(0, text.length()) < maxLength) {
            text += Character.toString(codepoint);
            typed.kick(10);
        }
        return true;
    }

    public boolean keyPressed(int key, boolean control) {
        if (!focused) return false;

        if (key == InputConstants.KEY_ESCAPE) {
            focused = false;
        } else if (key == InputConstants.KEY_V && (control || InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI))) {
            String clip = net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard();
            clip.codePoints().filter(allowed::test).forEach(c -> {
                if (text.codePointCount(0, text.length()) < maxLength) text += Character.toString(c);
            });
            typed.kick(10);
        } else if (key == InputConstants.KEY_BACKSPACE && !text.isEmpty()) {
            int cut = control ? 0 : text.offsetByCodePoints(text.length(), -1);
            ghost = text.substring(cut);
            ghostFade.set(1);
            text = text.substring(0, cut);
        }

        return true;
    }
}
