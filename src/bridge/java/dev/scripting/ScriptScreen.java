package dev.scripting;

import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.render.RenderOverlayEvent;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A window built by a script ({@code openScreen("Title") { label(..); button(..) { } }}): a centred card in the client's
 * look with widgets stacked top to bottom. Drawn with Renderer2D on the overlay pass; clicks use the overlay's mouse.
 */
public final class ScriptScreen extends Screen {
    private static final float PAD = 12, GAP = 6, ROW = 22, TITLE = 30;

    public final String script;
    private final String heading;
    private final float cardWidth;
    private final List<Widget> widgets = new ArrayList<>();
    private Runnable onClose = () -> { };
    private float mouseX, mouseY;
    private float left, top;
    private TextField focused;

    public ScriptScreen(String script, String title, float width) {
        super(Component.literal(title));
        this.script = script;
        this.heading = title;
        this.cardWidth = Math.max(160, width);
    }

    // ---------------------------------------------------------------- builder

    public abstract static class Widget {
        float x, y, w, h = ROW;
        boolean hovered(ScriptScreen s) { return s.mouseX >= x && s.mouseX < x + w && s.mouseY >= y && s.mouseY < y + h; }
        abstract void draw(ScriptScreen s, Renderer2D r);
        void click(ScriptScreen s) { }
    }

    public final class Label extends Widget {
        public String text;
        Label(String text) { this.text = text; h = 14; }
        void draw(ScriptScreen s, Renderer2D r) {
            r.text(Theme.REGULAR, text, x, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, y + h / 2), Theme.DESCRIPTION_SIZE, Theme.LABEL);
        }
    }

    public final class Button extends Widget {
        public String text;
        private final Runnable action;
        Button(String text, Runnable action) { this.text = text; this.action = action; }
        void draw(ScriptScreen s, Renderer2D r) {
            boolean over = hovered(s);
            r.rect(x, y, w, h, 6, over ? Color.withAlpha(Theme.accentNow(), 0x55) : Theme.FIELD);
            r.outline(x, y, w, h, 6, 1, over ? Theme.accentNow() : Theme.FIELD_BORDER);
            float tw = Theme.MEDIUM.width(text, Theme.LABEL_SIZE);
            r.text(Theme.MEDIUM, text, x + (w - tw) / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + h / 2), Theme.LABEL_SIZE, Theme.TEXT);
        }
        void click(ScriptScreen s) { s.guard("button " + text, action); }
    }

    public final class Toggle extends Widget {
        public String text;
        public boolean value;
        private final Consumer<Boolean> action;
        Toggle(String text, boolean value, Consumer<Boolean> action) { this.text = text; this.value = value; this.action = action; }
        void draw(ScriptScreen s, Renderer2D r) {
            float sw = 26, sh = 14, sx = x + w - sw, sy = y + (h - sh) / 2;
            r.rect(sx, sy, sw, sh, sh / 2, value ? Theme.accentNow() : Theme.SWITCH_OFF);
            r.circle(value ? sx + sw - sh / 2 : sx + sh / 2, sy + sh / 2, sh / 2 - 2, value ? Theme.TEXT : Theme.KNOB_OFF);
            r.text(Theme.MEDIUM, text, x, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + h / 2), Theme.LABEL_SIZE, Theme.TEXT_80);
        }
        void click(ScriptScreen s) {
            value = !value;
            s.guard("toggle " + text, () -> action.accept(value));
        }
    }

    public final class TextField extends Widget {
        public String text;
        public final String placeholder;
        private final Consumer<String> onChange;
        TextField(String placeholder, String text, Consumer<String> onChange) { this.placeholder = placeholder; this.text = text; this.onChange = onChange; }
        void draw(ScriptScreen s, Renderer2D r) {
            boolean focus = s.focused == this;
            r.rect(x, y, w, h, 6, Theme.FIELD);
            r.outline(x, y, w, h, 6, 1, focus ? Theme.accentNow() : Theme.FIELD_BORDER);
            boolean empty = text.isEmpty();
            String shown = empty ? placeholder : text;
            float ty = Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, y + h / 2);
            r.pushClip(x + 4, y, w - 8, h);
            r.text(Theme.REGULAR, shown, x + 8, ty, Theme.LABEL_SIZE, empty ? Theme.MUTED : Theme.TEXT);
            if (focus && (System.currentTimeMillis() / 500) % 2 == 0) {
                float cx = x + 8 + (empty ? 0 : Theme.REGULAR.width(text, Theme.LABEL_SIZE)) + 1;
                r.rect(cx, y + 5, 1, h - 10, Theme.TEXT);
            }
            r.popClip();
        }
        void click(ScriptScreen s) { s.focused = this; }
        void changed(ScriptScreen s) { s.guard("text field", () -> onChange.accept(text)); }
    }

    public final class ListBox extends Widget {
        public final List<String> items;
        public int selected = -1;
        private final Consumer<String> action;
        private final int rows;
        private int scroll;
        ListBox(List<String> items, int rows, Consumer<String> action) {
            this.items = new ArrayList<>(items);
            this.rows = Math.max(1, rows);
            this.action = action;
            h = this.rows * 18 + 4;
        }
        void draw(ScriptScreen s, Renderer2D r) {
            r.rect(x, y, w, h, 6, Theme.FIELD);
            r.pushClip(x, y, w, h);
            for (int i = 0; i < rows && i + scroll < items.size(); i++) {
                int index = i + scroll;
                float ry = y + 2 + i * 18;
                boolean over = s.mouseX >= x && s.mouseX < x + w && s.mouseY >= ry && s.mouseY < ry + 18;
                if (index == selected) r.rect(x + 2, ry, w - 4, 18, 4, Color.withAlpha(Theme.accentNow(), 0x55));
                else if (over) r.rect(x + 2, ry, w - 4, 18, 4, Theme.CARD_BORDER);
                r.text(Theme.REGULAR, items.get(index), x + 8, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, ry + 9), Theme.LABEL_SIZE, Theme.TEXT_80);
            }
            r.popClip();
        }
        void click(ScriptScreen s) {
            int index = scroll + (int) ((s.mouseY - y - 2) / 18);
            if (index < 0 || index >= items.size()) return;
            selected = index;
            String item = items.get(index);
            s.guard("list", () -> action.accept(item));
        }
        void scroll(double amount) {
            scroll = Math.clamp(scroll - (int) Math.signum(amount), 0, Math.max(0, items.size() - rows));
        }
        public void setItems(List<String> next) {
            items.clear();
            items.addAll(next);
            selected = -1;
            scroll = 0;
        }
    }

    public Label label(String text) { return add(new Label(text)); }
    public Button button(String text, Runnable action) { return add(new Button(text, action)); }
    public Toggle toggle(String text, boolean value, Consumer<Boolean> action) { return add(new Toggle(text, value, action)); }
    public TextField textField(String placeholder, String text, Consumer<String> onChange) { return add(new TextField(placeholder, text, onChange)); }
    public ListBox list(List<String> items, int rows, Consumer<String> action) { return add(new ListBox(items, rows, action)); }
    public void space(float height) { Label gap = new Label(""); gap.h = height; widgets.add(gap); }
    public void onClose(Runnable action) { onClose = action; }
    public void close() { minecraft.gui.setScreen(null); }

    private <W extends Widget> W add(W widget) {
        widgets.add(widget);
        return widget;
    }

    private void guard(String where, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            ScriptManager.get().runtimeError(script, null, "screen " + where, t);
        }
    }

    // ---------------------------------------------------------------- screen

    @Override
    protected void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
        minecraft.textInputManager().startTextInput(this);
    }

    @Override
    public void removed() {
        Ruhtles.EVENT_BUS.unsubscribe(this);
        minecraft.textInputManager().stopTextInput(this);
        guard("onClose", onClose);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        if (minecraft.level == null) extractPanorama(graphics, a);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onRender(RenderOverlayEvent event) {
        if (minecraft.gui.screen() != this) return;
        Renderer2D r = event.renderer;
        mouseX = (float) event.mouseX;
        mouseY = (float) event.mouseY;
        float height = TITLE + PAD;
        for (Widget widget : widgets) height += widget.h + GAP;
        left = (r.width() - cardWidth) / 2;
        top = Math.max(8, (r.height() - height) / 2);

        r.rect(0, 0, r.width(), r.height(), 0x66000000);
        r.shadow(left, top + 4, cardWidth, height, 12, 24, 0x99000000);
        r.rect(left, top, cardWidth, height, 12, Theme.POPOVER);
        r.outline(left, top, cardWidth, height, 12, 1, Theme.CARD_BORDER);
        r.text(Theme.BOLD, heading, left + PAD, Theme.textY(Theme.BOLD, Theme.TITLE_SIZE, top + TITLE / 2 + 2), Theme.TITLE_SIZE, Theme.TEXT);

        float y = top + TITLE;
        for (Widget widget : widgets) {
            widget.x = left + PAD;
            widget.y = y;
            widget.w = cardWidth - PAD * 2;
            try {
                widget.draw(this, r);
            } catch (Throwable t) {
                ScriptManager.get().runtimeError(script, null, "screen draw", t);
            }
            y += widget.h + GAP;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
        focused = null;
        for (Widget widget : widgets) {
            if (widget.hovered(this)) {
                widget.click(this);
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        for (Widget widget : widgets) if (widget instanceof ListBox list && widget.hovered(this)) list.scroll(scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (focused != null) {
            int key = event.key();
            if (key == InputConstants.KEY_BACKSPACE && !focused.text.isEmpty()) {
                focused.text = focused.text.substring(0, focused.text.offsetByCodePoints(focused.text.length(), -1));
                focused.changed(this);
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN) {
                focused = null;
                return true;
            }
            if (key != InputConstants.KEY_ESCAPE) return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (focused == null) return false;
        if (focused.text.length() < 256) {
            focused.text += Character.toString(event.codepoint());
            focused.changed(this);
        }
        return true;
    }
}
