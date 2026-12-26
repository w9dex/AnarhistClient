package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.core.module.setting.NumberSetting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

public class SliderComponent extends Component<NumberSetting> {
    private static final float HEIGHT = 27;
    private static final float LABEL_CENTER = 11.4f;
    private static final float TRACK_Y = 22.4f;
    private static final float TRACK_HEIGHT = 4;
    private static final float KNOB_RADIUS = 5;
    private static final float GRAB_TOP = 16;
    private static final long DOUBLE_CLICK_MS = 320;

    private final Animation fill;
    private final Animation grab = new Animation(0);
    private final Animation bubble = new Animation(0);
    private final Animation editing = new Animation(0);
    private final Animation valueHover = new Animation(0);
    private final Animation offDefault;
    private final Spring pop = new Spring(0);
    private final Spring stretch = new Spring(0);
    private final Spring resetRing = new Spring(0);
    private final Spring shake = new Spring(0);
    private static @org.jspecify.annotations.Nullable NumberSetting held;

    private boolean dragging;
    private double lastValue;
    private float lastKnobX = Float.NaN;
    private long lastClick;
    private float resetX;
    private boolean typing;
    private String typed = "";
    private float valueLeft;
    private float valueRight;

    public SliderComponent(NumberSetting setting) {
        super(setting);
        fill = new Animation((float) setting.progress());
        offDefault = new Animation(Math.abs(setting.get() - setting.defaultValue) < setting.step / 2 ? 0 : 1);
        lastValue = setting.get();
    }

    public static boolean isHeld(NumberSetting setting) {
        return held == setting;
    }

    @Override
    public float height() {
        return HEIGHT;
    }

    @Override
    public Kind kind() {
        return Kind.SLIDER;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        if (dragging) {
            double before = setting.get();
            setting.setProgress((context.mouseX - x) / width);
            if (setting.get() != before) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SLIDER_TICK, 0.6f);
        }
        if (setting.get() != lastValue) {
            pop.kick(dragging ? 2.5f : 6);
            lastValue = setting.get();
        }

        float active = context.animate(grab, dragging ? 1 : 0);
        label(r, x, y + LABEL_CENTER, Math.max(active, editing.get()));

        renderValue(context, r, active);

        float progress = dragging ? fill.update((float) setting.progress(), context.delta, context.theme.speed * 2.2f)
            : context.animate(fill, (float) setting.progress());
        float trackY = y + TRACK_Y;
        r.rect(x, trackY, width, TRACK_HEIGHT, TRACK_HEIGHT / 2, Theme.TRACK);
        r.rect(x, trackY, Math.max(TRACK_HEIGHT, width * progress), TRACK_HEIGHT, TRACK_HEIGHT / 2, context.theme.accent);

        double range = setting.max - setting.min;
        float defaultX = x + width * (float) ((setting.defaultValue - setting.min) / range);
        boolean atDefault = Math.abs(setting.get() - setting.defaultValue) < setting.step / 2;
        float tick = context.animate(offDefault, atDefault ? 0 : 1, 1.4f);
        if (tick > 0.01f) {
            float tickAlpha = (0.25f + 0.5f * Math.max(hover.get(), active)) * tick;
            float tickHeight = TRACK_HEIGHT + 5 * Animation.easeOutBack(tick);
            r.rect(defaultX - 0.75f, trackY + TRACK_HEIGHT / 2 - tickHeight / 2, 1.5f, tickHeight, 0.75f, Color.multiplyAlpha(Color.WHITE, tickAlpha * 0.6f));
        }

        float knobX = x + width * progress;
        float knobY = trackY + TRACK_HEIGHT / 2;
        float speed = Float.isNaN(lastKnobX) || context.delta <= 0 ? 0 : (knobX - lastKnobX) / context.delta;
        lastKnobX = knobX;
        float squash = context.spring(stretch, Math.clamp(Math.abs(speed) / 900, 0, 0.45f), 380, 22);

        float glow = Math.max(active, hover.get() * 0.6f);
        if (glow > 0.01f) r.circle(knobX, knobY, KNOB_RADIUS + 4.5f * glow, Color.multiplyAlpha(context.theme.accent, 0.12f * glow));

        float ring = context.spring(resetRing, 0, 140, 11);
        if (ring > 0.01f) {
            r.circleOutline(resetX, knobY, KNOB_RADIUS + (1 - ring) * 10, 1.4f, Color.multiplyAlpha(context.theme.accent, ring));
        }

        float radius = KNOB_RADIUS + 0.6f * hover.get() + 0.6f * active;
        float knobWidth = radius * 2 * (1 + squash);
        float knobHeight = radius * 2 * (1 - squash * 0.35f);
        r.shadow(knobX - knobWidth / 2, knobY - knobHeight / 2 + 0.6f, knobWidth, knobHeight, knobHeight / 2, 2.5f, 0x55000000);
        r.rect(knobX - knobWidth / 2, knobY - knobHeight / 2, knobWidth, knobHeight, knobHeight / 2, Color.lerp(context.theme.accent, Color.WHITE, 0.15f));

        renderBubble(context, r, knobX, trackY, active);
    }

    private void renderValue(GuiContext context, Renderer2D r, float active) {
        float edit = context.animate(editing, typing ? 1 : 0, 1.4f);
        String value = typing ? typed : setting.format();
        float popped = context.spring(pop, 0, 520, 18);
        float jiggle = context.spring(shake, 0, 600, 10);
        float valueWidth = Theme.MEDIUM.width(value, Theme.LABEL_SIZE);
        float right = x + width + jiggle * 2;
        float valueX = right - valueWidth;
        float valueCenter = y + LABEL_CENTER;
        valueLeft = valueX - 6;
        valueRight = x + width;
        boolean overValue = !dragging && context.isHovered(valueLeft, y, valueRight - valueLeft + 2, GRAB_TOP);
        float over = context.animate(valueHover, overValue ? 1 : 0, 1.3f);
        if (overValue && !typing) {
            context.tooltip(Lang.tr(setting.name), Lang.tr("Click to type a value, double click to reset"));
        }

        float fieldAlpha = Math.max(over * 0.6f, edit);
        if (fieldAlpha > 0.01f) {
            float fieldWidth = Math.max(valueWidth, typing ? 18 : 0) + 10;
            r.rect(right - fieldWidth + 4, valueCenter - 7.5f, fieldWidth, 15, 5, Color.multiplyAlpha(0x14FFFFFF, fieldAlpha));
            if (edit > 0.01f) r.outline(right - fieldWidth + 4, valueCenter - 7.5f, fieldWidth, 15, 5, 1, Color.multiplyAlpha(context.theme.accent, edit));
        }

        r.push();
        float valueScale = 1 + Math.clamp(popped, -0.15f, 0.3f) * 0.6f;
        r.translate(right, valueCenter);
        r.scale(valueScale, valueScale);
        r.translate(-right, -valueCenter);
        r.text(Theme.MEDIUM, value, valueX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, valueCenter), Theme.LABEL_SIZE, Theme.TEXT);
        r.pop();

        if (typing && (context.time * 2) % 2 < 1.2f) {
            r.rect(right + 1.5f, valueCenter - 5, 1, 10, 0.5f, context.theme.accent);
        }
    }

    private void renderBubble(GuiContext context, Renderer2D r, float knobX, float trackY, float active) {
        float shown = context.animate(bubble, dragging ? 1 : 0, 1.5f);
        if (shown <= 0.01f) return;
        String value = setting.format();
        float size = 8.5f;
        float w = Theme.MEDIUM.width(value, size) + 10;
        float h = 13;
        float in = Animation.easeOutBack(shown);
        float bx = Math.clamp(knobX - w / 2, x - 4, x + width - w + 4);
        float by = trackY - 9 - h * in;
        r.pushAlpha(Animation.clamp01(shown * 1.5f));
        r.shadow(bx, by, w, h, h / 2, 8, Color.multiplyAlpha(context.theme.accent, 0.35f * shown));
        r.rect(bx, by, w, h, h / 2, Color.lerp(context.theme.accent, Color.WHITE, 0.12f));
        r.text(Theme.MEDIUM, value, bx + 5, Theme.textY(Theme.MEDIUM, size, by + h / 2), size, 0xFF0B0B0D);
        r.popAlpha();
    }

    private void reset() {
        setting.reset();
        resetX = x + width * (float) setting.progress();
        resetRing.set(1);
        pop.kick(8);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (typing && !isOver(mouseX, mouseY)) {
            commit();
            return false;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT || !isOver(mouseX, mouseY)) return false;

        long now = System.currentTimeMillis();
        boolean doubleClick = now - lastClick < DOUBLE_CLICK_MS;
        lastClick = now;
        if (doubleClick) {
            typing = false;
            dragging = false;
            if (held == setting) held = null;
            reset();
            return true;
        }

        if (mouseY < y + GRAB_TOP) {
            if (mouseX >= valueLeft && mouseX <= valueRight + 2 && !typing) {
                typing = true;
                typed = setting.format();
                return true;
            }
            return true;
        }

        if (typing) commit();
        dragging = true;
        held = setting;
        dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SLIDER_GRAB);
        setting.setProgress((mouseX - x) / width);
        return true;
    }

    @Override
    public void mouseReleased(float mouseX, float mouseY, int button) {
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            if (dragging) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SLIDER_RELEASE);
            dragging = false;
            if (held == setting) held = null;
        }
    }

    @Override
    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY) || !Keys.shiftDown() || dragging) return false;
        setting.set(setting.get() + Math.signum(amount) * setting.step);
        return true;
    }

    @Override
    public boolean keyPressed(int key) {
        if (!typing) return false;
        int digit = Keys.digit(key);
        if (digit >= 0) {
            if (typed.length() < 12) typed += digit;
        } else if (Keys.isDot(key)) {
            if (!typed.contains(".") && setting.step < 1) typed += typed.isEmpty() ? "0." : ".";
        } else if (Keys.isMinus(key)) {
            if (setting.min < 0) typed = typed.startsWith("-") ? typed.substring(1) : "-" + typed;
        } else if (key == InputConstants.KEY_BACKSPACE) {
            if (!typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
        } else if (Keys.isEnter(key)) {
            commit();
        } else if (key == InputConstants.KEY_ESCAPE) {
            typing = false;
        }
        return true;
    }

    private void commit() {
        typing = false;
        try {
            double number = Double.parseDouble(typed);
            if (!Double.isFinite(number)) throw new NumberFormatException();
            if (number < setting.min || number > setting.max) shake.kick(8);
            setting.set(number);
            pop.kick(8);
        } catch (NumberFormatException e) {
            shake.kick(8);
        }
    }

    @Override
    public boolean isCapturingKeys() {
        return typing;
    }

    @Override
    public void cancelInput() {
        if (typing) commit();
    }
}
