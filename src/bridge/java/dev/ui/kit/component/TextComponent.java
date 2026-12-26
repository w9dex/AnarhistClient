package dev.ui.kit.component;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.TextSetting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;

public class TextComponent extends Component<TextSetting> {
    private static final float HEIGHT = 36;
    private static final float LABEL_CENTER = 7;
    private static final float FIELD_Y = 14;
    private static final float FIELD_HEIGHT = 21;
    private static final float RADIUS = 7;
    private static final float PAD = 8;
    private static final float SIZE = Theme.LABEL_SIZE;

    private final Animation focus = new Animation(0);
    private final Animation fieldHover = new Animation(0);
    private final Animation filled;
    private final Animation caretX = new Animation(-1);
    private final Animation scroll = new Animation(0);
    private final Animation selection = new Animation(0);
    private final Spring typed = new Spring(0);
    private final Spring shake = new Spring(0);

    private boolean focused;
    private int cursor;
    private int anchor;
    private float scrollTarget;
    private long caretMoved;

    public TextComponent(TextSetting setting) {
        super(setting);
        filled = new Animation(setting.get().isEmpty() ? 0 : 1);
        cursor = setting.get().length();
        anchor = cursor;
    }

    @Override
    public float height() {
        return HEIGHT;
    }

    @Override
    public Kind kind() {
        return Kind.SLIDER;
    }

    private String text() {
        return setting.get();
    }

    private float fieldY() {
        return y + FIELD_Y;
    }

    private boolean overField(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= fieldY() && mouseY < fieldY() + FIELD_HEIGHT;
    }

    @Override
    protected void draw(GuiContext context, Renderer2D r) {
        String text = text();
        cursor = Math.min(cursor, text.length());
        anchor = Math.min(anchor, text.length());

        float focused = context.animate(focus, this.focused ? 1 : 0, 1.2f);
        float hovered = context.animate(fieldHover, context.isHovered(x, fieldY(), width, FIELD_HEIGHT) ? 1 : 0, 1.2f);
        float bump = context.spring(typed, 0, 700, 18);
        float wobble = context.spring(shake, 0, 900, 14);
        label(r, x, y + LABEL_CENTER, focused);

        float fx = x + wobble;
        float fy = fieldY();
        if (focused > 0.01f) r.shadow(fx, fy, width, FIELD_HEIGHT, RADIUS, 6, Color.multiplyAlpha(context.theme.accent, 0.08f * focused));
        r.rect(fx, fy, width, FIELD_HEIGHT, RADIUS, Color.lerp(Theme.FIELD, 0x14FFFFFF, Math.max(hovered * 0.6f, focused)));
        r.outline(fx, fy, width, FIELD_HEIGHT, RADIUS, 1, Color.lerp(Theme.FIELD_BORDER, Color.multiplyAlpha(context.theme.accent, 0.35f), focused));

        float available = width - PAD * 2;
        float centerY = fy + FIELD_HEIGHT / 2;
        float textY = Theme.textY(Theme.MEDIUM, SIZE, centerY);

        float caretOffset = Theme.MEDIUM.width(text.substring(0, cursor), SIZE);
        float full = Theme.MEDIUM.width(text, SIZE);
        if (caretOffset - scrollTarget > available - 2) scrollTarget = caretOffset - available + 2;
        if (caretOffset - scrollTarget < 0) scrollTarget = Math.max(0, caretOffset - available * 0.3f);
        scrollTarget = Math.clamp(scrollTarget, 0, Math.max(0, full - available + 2));
        float shift = context.animate(scroll, scrollTarget, 2.2f);
        float textX = fx + PAD - shift;

        r.pushClip(fx + 6, fy, width - 12, FIELD_HEIGHT);
        float hasText = context.animate(filled, text.isEmpty() ? 0 : 1, 1.6f);
        if (hasText < 0.999f && !setting.placeholder.isEmpty()) {
            r.text(Theme.REGULAR, Lang.tr(setting.placeholder), fx + PAD + focused * 2 + hasText * 10, Theme.textY(Theme.REGULAR, SIZE, centerY), SIZE,
                Color.multiplyAlpha(Theme.MUTED, (1 - focused * 0.4f) * (1 - hasText)));
        }

        boolean selecting = this.focused && anchor != cursor;
        float selected = context.animate(selection, selecting ? 1 : 0, 1.8f);
        if (selected > 0.01f && anchor != cursor) {
            int from = Math.min(anchor, cursor);
            int to = Math.max(anchor, cursor);
            float left = textX + Theme.MEDIUM.width(text.substring(0, from), SIZE);
            float right = textX + Theme.MEDIUM.width(text.substring(0, to), SIZE);
            float middle = (left + right) / 2;
            float half = (right - left) / 2 * Animation.easeOutCubic(selected);
            r.rect(middle - half - 1, centerY - 6.5f, half * 2 + 2, 13, 3, Color.multiplyAlpha(context.theme.accent, 0.3f * selected));
        }

        if (!text.isEmpty()) r.text(Theme.MEDIUM, text, textX, textY - bump, SIZE, Color.lerp(Theme.TEXT_80, Theme.TEXT, Math.max(focused, hovered * 0.5f)));

        float target = textX + caretOffset - fx;
        if (caretX.get() < 0) caretX.set(target);
        float caret = fx + context.animate(caretX, target, 3);
        if (focused > 0.01f) {
            float since = (System.nanoTime() - caretMoved) / 1.0e9f;
            float blink = !this.focused || since < 0.5f ? 1 : (float) (0.5 + 0.5 * Math.cos((since - 0.5f) * 7));
            r.rect(caret, centerY - 6 * focused, 1, 12 * focused, 0.5f, Color.multiplyAlpha(context.theme.accent, blink * focused));
        }
        r.popClip();

        if (shift > 0.5f) r.text(Theme.MEDIUM, "‹", fx + 2.5f, textY, SIZE * 0.9f, Color.multiplyAlpha(Theme.MUTED, 0.9f));
        if (full - shift > available + 0.5f) r.text(Theme.MEDIUM, "›", fx + width - 6.5f, textY, SIZE * 0.9f, Color.multiplyAlpha(Theme.MUTED, 0.9f));
    }

    private int indexAt(float mouseX) {
        String text = text();
        float local = mouseX - (x + PAD - scroll.get());
        float left = 0;
        for (int i = 0; i < text.length(); ) {
            int next = text.offsetByCodePoints(i, 1);
            float charWidth = Theme.MEDIUM.width(text.substring(i, next), SIZE);
            if (local < left + charWidth / 2) return i;
            left += charWidth;
            i = next;
        }
        return text.length();
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!overField(mouseX, mouseY)) {
            focused = false;
            return false;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            setting.set("");
            cursor = anchor = 0;
            focused = true;
            shake.kick(-30);
            moved();
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;

        int index = indexAt(mouseX);
        if (focused && Keys.shiftDown()) {
            cursor = index;
        } else {
            cursor = anchor = index;
        }
        focused = true;
        moved();
        return true;
    }

    @Override
    public boolean charTyped(int codepoint) {
        if (!focused) return false;
        if (Character.isISOControl(codepoint)) return true;
        insert(Character.toString(codepoint));
        return true;
    }

    @Override
    public boolean keyPressed(int key) {
        if (!focused) return false;
        if (KeybindSetting.isMouse(key)) return true;
        Minecraft mc = Minecraft.getInstance();
        boolean control = mc.hasControlDown();
        boolean shift = Keys.shiftDown();
        String text = text();

        if (key == InputConstants.KEY_ESCAPE || Keys.isEnter(key)) {
            focused = false;
            anchor = cursor;
        } else if (control && key == InputConstants.KEY_A) {
            anchor = 0;
            cursor = text.length();
            moved();
        } else if (control && (key == InputConstants.KEY_C || key == InputConstants.KEY_X)) {
            if (anchor != cursor) {
                mc.keyboardHandler.setClipboard(text.substring(Math.min(anchor, cursor), Math.max(anchor, cursor)));
                if (key == InputConstants.KEY_X) insert("");
            }
        } else if (control && key == InputConstants.KEY_V) {
            insert(mc.keyboardHandler.getClipboard());
        } else if (key == InputConstants.KEY_BACKSPACE) {
            if (anchor != cursor) insert("");
            else if (cursor > 0) remove(control ? 0 : text.offsetByCodePoints(cursor, -1), cursor);
            else shake.kick(-20);
        } else if (key == InputConstants.KEY_DELETE) {
            if (anchor != cursor) insert("");
            else if (cursor < text.length()) remove(cursor, control ? text.length() : text.offsetByCodePoints(cursor, 1));
            else shake.kick(20);
        } else if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) {
            boolean left = key == InputConstants.KEY_LEFT;
            if (!shift && anchor != cursor) {
                cursor = left ? Math.min(anchor, cursor) : Math.max(anchor, cursor);
            } else if (left) {
                cursor = control ? wordStart(text, cursor) : cursor > 0 ? text.offsetByCodePoints(cursor, -1) : 0;
            } else {
                cursor = control ? wordEnd(text, cursor) : cursor < text.length() ? text.offsetByCodePoints(cursor, 1) : text.length();
            }
            if (!shift) anchor = cursor;
            moved();
        } else if (key == InputConstants.KEY_HOME || key == InputConstants.KEY_END) {
            cursor = key == InputConstants.KEY_HOME ? 0 : text.length();
            if (!shift) anchor = cursor;
            moved();
        }
        return true;
    }

    private static int wordStart(String text, int from) {
        int i = from;
        while (i > 0 && text.charAt(i - 1) == ' ') i--;
        while (i > 0 && text.charAt(i - 1) != ' ') i--;
        return i;
    }

    private static int wordEnd(String text, int from) {
        int i = from;
        while (i < text.length() && text.charAt(i) == ' ') i++;
        while (i < text.length() && text.charAt(i) != ' ') i++;
        return i;
    }

    private void insert(String piece) {
        String text = text();
        int from = Math.min(anchor, cursor);
        int to = Math.max(anchor, cursor);
        String clean = piece.replaceAll("[\\r\\n\\t]+", " ");
        int room = setting.maxLength - (text.codePointCount(0, from) + text.codePointCount(to, text.length()));
        if (room <= 0 && !clean.isEmpty()) {
            shake.kick(25);
            return;
        }
        if (clean.codePointCount(0, clean.length()) > room) clean = clean.substring(0, clean.offsetByCodePoints(0, Math.max(0, room)));
        setting.set(text.substring(0, from) + clean + text.substring(to));
        cursor = anchor = Math.min(from + clean.length(), text().length());
        if (!clean.isEmpty()) {
            typed.kick(8);
            dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.TEXT_TYPE, 0.7f);
        }
        moved();
    }

    private void remove(int from, int to) {
        String text = text();
        setting.set(text.substring(0, from) + text.substring(to));
        cursor = anchor = Math.min(from, text().length());
        typed.kick(-4);
        dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.TEXT_DELETE, 0.7f);
        moved();
    }

    private void moved() {
        caretMoved = System.nanoTime();
    }

    @Override
    public boolean isCapturingKeys() {
        return focused;
    }

    @Override
    public void cancelInput() {
        focused = false;
        anchor = cursor;
    }
}
