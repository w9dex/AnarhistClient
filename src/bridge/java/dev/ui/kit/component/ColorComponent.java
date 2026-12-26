package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.core.module.setting.ColorSetting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.Locale;

public class ColorComponent extends Component<ColorSetting> {
    private static final float ROW_HEIGHT = 26;
    private static final float PICKER_HEIGHT = 96;
    private static final float SQUARE_HEIGHT = 58;
    private static final float BAR_HEIGHT = 7;
    private static final float SWATCH_RADIUS = 7;
    private static final float PILL_HEIGHT = 14;
    private static final float PILL_PADDING = 6;
    private static final int[] HUES = { 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000 };

    private enum Drag { NONE, SQUARE, HUE, ALPHA }

    private final Animation open = new Animation(0);
    private final Spring swatchPop = new Spring(0);
    private final Animation squareGrab = new Animation(0);
    private final Animation hueGrab = new Animation(0);
    private final Animation alphaGrab = new Animation(0);
    private final Animation themeOn = new Animation(0);
    private boolean expanded;
    private Drag drag = Drag.NONE;
    private float hue;
    private float saturation;
    private float brightness;
    private float alpha;
    private int lastColor;
    private float pillX;
    private float pillWidth;

    public ColorComponent(ColorSetting setting) {
        super(setting);
        readColor();
    }

    @Override
    public float height() {
        return ROW_HEIGHT + PICKER_HEIGHT * Animation.easeInOutCubic(open.get());
    }

    @Override
    public Kind kind() {
        return Kind.INLINE;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        if (setting.get() != lastColor) {
            readColor();
            swatchPop.kick(3);
        }
        float progress = context.animate(open, expanded ? 1 : 0, 0.9f);
        float centerY = y + ROW_HEIGHT / 2;
        label(r, x, centerY, progress);

        int color = setting.getColor();
        String hex = Color.alpha(color) == 255 ? String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF) : String.format(Locale.ROOT, "#%08X", color);
        float hexWidth = Theme.REGULAR.width(hex, Theme.LABEL_SIZE);
        float hexX = x + width - hexWidth;
        r.text(Theme.REGULAR, hex, hexX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, Theme.TEXT_80);

        float swatchX = hexX - 13;
        if (setting.isThemeable()) drawThemePill(context, r, swatchX - SWATCH_RADIUS - 6, centerY);
        float pop = context.spring(swatchPop, 0, 500, 14);
        float radius = SWATCH_RADIUS * (1 + pop * 0.08f) + hover.get() * 0.6f;
        if (Color.alpha(color) < 255) {
            r.circle(swatchX, centerY, radius, 0xFF5A5A5A);
            r.rect(swatchX - radius * 0.7f, centerY - radius * 0.7f, radius * 0.7f, radius * 0.7f, 1, 0xFFB0B0B0);
            r.rect(swatchX, centerY, radius * 0.7f, radius * 0.7f, 1, 0xFFB0B0B0);
        }
        r.circle(swatchX, centerY, radius, color);
        r.circleOutline(swatchX, centerY, radius, 1, 0x33FFFFFF);
        if (progress > 0.01f) r.circleOutline(swatchX, centerY, radius + 2.5f * progress, 1, Color.multiplyAlpha(0x55FFFFFF, progress));

        if (progress <= 0.001f) return;
        updateDrag(context.mouseX, context.mouseY);

        float top = y + ROW_HEIGHT + 2;
        r.pushAlpha(Animation.clamp01(progress * 1.4f - 0.2f));
        int hueColor = Color.hsv(hue, 1, 1);
        r.rect(x, top, width, SQUARE_HEIGHT, 6, hueColor);
        r.horizontalGradient(x, top, width, SQUARE_HEIGHT, 6, Color.WHITE, 0x00FFFFFF);
        r.verticalGradient(x, top, width, SQUARE_HEIGHT, 6, 0x00000000, Color.BLACK);
        r.outline(x, top, width, SQUARE_HEIGHT, 6, 1, Theme.FIELD_BORDER);

        float cursorX = x + saturation * width;
        float cursorY = top + (1 - brightness) * SQUARE_HEIGHT;
        float grabbed = 1 + 0.3f * Animation.easeOutBack(context.animate(squareGrab, drag == Drag.SQUARE ? 1 : 0, 1.6f));
        r.circle(cursorX, cursorY, 4.5f * grabbed, 0x55000000);
        r.circleOutline(cursorX, cursorY, 4 * grabbed, 1.5f, Color.WHITE);

        float hueY = top + SQUARE_HEIGHT + 8;
        float segment = width / (HUES.length - 1);
        for (int i = 0; i < HUES.length - 1; i++) {
            float left = i == 0 ? BAR_HEIGHT / 2 : 0;
            float right = i == HUES.length - 2 ? BAR_HEIGHT / 2 : 0;
            float overlap = right == 0 ? 0.5f : 0;
            r.gradient(x + i * segment, hueY, segment + overlap, BAR_HEIGHT, left, right, right, left, HUES[i], HUES[i + 1], HUES[i + 1], HUES[i]);
        }
        knob(r, x + hue * width, hueY + BAR_HEIGHT / 2, hueColor, context.animate(hueGrab, drag == Drag.HUE ? 1 : 0, 1.6f));

        float alphaY = hueY + BAR_HEIGHT + 8;
        int opaque = Color.withAlpha(color, 255);
        r.rect(x, alphaY, width, BAR_HEIGHT, BAR_HEIGHT / 2, 0xFF2A2A2E);
        r.horizontalGradient(x, alphaY, width, BAR_HEIGHT, BAR_HEIGHT / 2, Color.withAlpha(opaque, 0), opaque);
        knob(r, x + alpha * width, alphaY + BAR_HEIGHT / 2, color, context.animate(alphaGrab, drag == Drag.ALPHA ? 1 : 0, 1.6f));
        r.popAlpha();
    }

    private void drawThemePill(GuiContext context, Renderer2D r, float right, float centerY) {
        float on = context.animate(themeOn, setting.isThemed() ? 1 : 0, 1.2f);
        String text = Lang.tr("Theme");
        pillWidth = Theme.REGULAR.width(text, Theme.HINT_SIZE) + PILL_PADDING * 2;
        pillX = right - pillWidth;
        float top = centerY - PILL_HEIGHT / 2;
        r.rect(pillX, top, pillWidth, PILL_HEIGHT, PILL_HEIGHT / 2, Color.lerp(Theme.FIELD, Color.withAlpha(Theme.accentNow(), 0.35f), on));
        r.outline(pillX, top, pillWidth, PILL_HEIGHT, PILL_HEIGHT / 2, 1, Theme.FIELD_BORDER);
        r.text(Theme.REGULAR, text, pillX + PILL_PADDING, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, centerY), Theme.HINT_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, on));
    }

    private void knob(Renderer2D r, float x, float y, int color, float grabbed) {
        float size = 4.6f + 0.8f * Animation.easeOutBack(grabbed);
        r.circle(x, y + 0.5f, size + 0.3f, 0x60000000);
        r.circle(x, y, size, Color.WHITE);
        r.circle(x, y, size - 1.6f, Color.withAlpha(color, 255));
    }

    private void updateDrag(float mouseX, float mouseY) {
        if (drag == Drag.NONE) return;
        float top = y + ROW_HEIGHT + 2;
        float horizontal = Math.clamp((mouseX - x) / width, 0, 1);

        switch (drag) {
            case SQUARE -> {
                saturation = horizontal;
                brightness = 1 - Math.clamp((mouseY - top) / SQUARE_HEIGHT, 0, 1);
            }
            case HUE -> hue = horizontal;
            case ALPHA -> alpha = horizontal;
            default -> {
            }
        }

        writeColor();
    }

    private void readColor() {
        int color = setting.get();
        float[] hsv = Color.toHsv(color);
        if (hsv[1] > 0 && hsv[2] > 0) hue = hsv[0];
        saturation = hsv[1];
        brightness = hsv[2];
        alpha = Color.alpha(color) / 255f;
        lastColor = color;
    }

    private void writeColor() {
        setting.set(Color.withAlpha(Color.hsv(hue, saturation, brightness), alpha));
        lastColor = setting.get();
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;
        dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.COLOR_PICK);

        if (mouseY < y + ROW_HEIGHT) {
            if (setting.isThemeable() && mouseX >= pillX && mouseX < pillX + pillWidth && button == InputConstants.MOUSE_BUTTON_LEFT) {
                setting.setThemed(!setting.isThemed());
                swatchPop.kick(4);
                return true;
            }
            if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) return false;
            expanded = !expanded;
            swatchPop.kick(expanded ? 5 : -3);
            return true;
        }

        if (button != InputConstants.MOUSE_BUTTON_LEFT || open.get() < 0.9f) return false;

        float top = y + ROW_HEIGHT + 2;
        float hueY = top + SQUARE_HEIGHT + 8;
        float alphaY = hueY + BAR_HEIGHT + 8;

        if (mouseY >= top && mouseY < top + SQUARE_HEIGHT) drag = Drag.SQUARE;
        else if (mouseY >= hueY - 4 && mouseY < hueY + BAR_HEIGHT + 4) drag = Drag.HUE;
        else if (mouseY >= alphaY - 4 && mouseY < alphaY + BAR_HEIGHT + 4) drag = Drag.ALPHA;
        else return true;

        updateDrag(mouseX, mouseY);
        return true;
    }

    @Override
    public void mouseReleased(float mouseX, float mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) drag = Drag.NONE;
    }
}
