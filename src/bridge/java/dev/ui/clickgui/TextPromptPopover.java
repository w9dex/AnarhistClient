package dev.ui.clickgui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;

import java.util.function.Predicate;

/** A small popover with one text field; Enter submits (the predicate returns false to keep it open), Esc cancels. */
final class TextPromptPopover implements Popover {
    private static final float WIDTH = 230;
    private static final float HEIGHT = 62;
    private static final int MAX = 64;

    private final Object owner;
    private final String title;
    private final Predicate<String> submit;
    private final float anchorX;
    private final float anchorY;
    private final Animation buttonHover = new Animation(0);
    private final Spring nudge = new Spring(0);
    private String text;
    private PopoverHost host;
    private float x;
    private float y;

    TextPromptPopover(Object owner, String title, String initial, float anchorX, float anchorY, Predicate<String> submit) {
        this.owner = owner;
        this.title = title;
        this.text = initial;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.submit = submit;
    }

    @Override
    public Object owner() {
        return owner;
    }

    boolean isCapturingKeys() {
        return true;
    }

    @Override
    public void render(GuiContext context, float open) {
        Renderer2D r = context.renderer;
        host = context.popovers;
        x = Math.min(anchorX + 8, context.screenWidth - WIDTH - 6);
        y = Math.max(6, Math.min(anchorY - 10, context.screenHeight - HEIGHT - 6));
        float grow = Animation.easeOutBack(open);
        r.pushAlpha(Math.min(1, open * 1.8f));
        r.push();
        float s = 0.85f + 0.15f * grow;
        r.translate(x, y);
        r.scale(s, s);
        r.translate(-x, -y);
        r.shadow(x, y + 6, WIDTH, HEIGHT, 8, 18, Color.multiplyAlpha(0xB0000000, Animation.easeOutCubic(open)));
        r.rect(x, y, WIDTH, HEIGHT, 8, Theme.POPOVER);
        r.text(Theme.MEDIUM, title, x + 12, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 13), Theme.LABEL_SIZE, Theme.TEXT);
        float shake = context.spring(nudge, 0, 700, 12);
        String ok = Lang.tr("OK");
        float bw = Theme.MEDIUM.width(ok, Theme.DESCRIPTION_SIZE) + 20;
        float fx = x + 10 + shake;
        float fy = y + 28;
        float fw = WIDTH - 20 - bw - 6;
        r.rect(fx, fy, fw, 24, 6, Theme.FIELD);
        r.outline(fx, fy, fw, 24, 6, 1, context.theme.accent(0.7f));
        String shown = text;
        while (Theme.REGULAR.width(shown, Theme.LABEL_SIZE) > fw - 16 && shown.length() > 1) shown = shown.substring(1);
        r.text(Theme.REGULAR, shown, fx + 8, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, fy + 12), Theme.LABEL_SIZE, Theme.TEXT);
        if ((System.currentTimeMillis() / 500) % 2 == 0) r.rect(fx + 9 + Theme.REGULAR.width(shown, Theme.LABEL_SIZE), fy + 6, 1, 12, context.theme.accent);
        float bx = x + WIDTH - 10 - bw;
        boolean over = context.mouseX >= bx && context.mouseX < bx + bw && context.mouseY >= fy && context.mouseY < fy + 24;
        float hv = context.animate(buttonHover, over ? 1 : 0, 1.4f);
        r.rect(bx, fy, bw, 24, 6, context.theme.accent(0.75f + 0.25f * hv));
        r.text(Theme.MEDIUM, ok, bx + 10, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, fy + 12), Theme.DESCRIPTION_SIZE, context.theme.onAccent());
        r.pop();
        r.popAlpha();
    }

    private void done() {
        String value = text.strip();
        if (value.isEmpty() || !submit.test(value)) {
            nudge.kick(60);
            return;
        }
        if (host != null) host.close();
    }

    void keyPressed(int key, boolean control) {
        switch (key) {
            case InputConstants.KEY_ESCAPE -> {
                if (host != null) host.close();
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> done();
            case InputConstants.KEY_BACKSPACE -> {
                if (!text.isEmpty()) text = control ? "" : text.substring(0, text.offsetByCodePoints(text.length(), -1));
            }
            case InputConstants.KEY_V -> {
                if (control) text = (text + Minecraft.getInstance().keyboardHandler.getClipboard()).replaceAll("[\\r\\n\\t]", " ");
            }
            default -> {
            }
        }
        if (text.length() > MAX) text = text.substring(0, MAX);
    }

    void charTyped(int codepoint) {
        if (text.length() < MAX) text += new String(Character.toChars(codepoint));
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;
        float bw = Theme.MEDIUM.width(Lang.tr("OK"), Theme.DESCRIPTION_SIZE) + 20;
        float bx = x + WIDTH - 10 - bw;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && mouseX >= bx && mouseX < bx + bw && mouseY >= y + 28 && mouseY < y + 52) done();
        return true;
    }

    @Override
    public boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + HEIGHT;
    }
}
