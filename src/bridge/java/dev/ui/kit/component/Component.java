package dev.ui.kit.component;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import dev.core.module.setting.Setting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

public abstract class Component<S extends Setting<?>> {
    public enum Kind {
        SLIDER,
        INLINE,
        CHECK
    }

    protected final S setting;
    protected final Animation hover = new Animation(0);
    protected float x;
    protected float y;
    protected float width;

    protected Component(S setting) {
        this.setting = setting;
    }

    public S setting() {
        return setting;
    }

    public abstract float height();

    public abstract Kind kind();

    public final void render(GuiContext context, float x, float y, float width) {
        this.x = x;
        this.y = y;
        this.width = width;

        boolean hovered = context.isHovered(x, y, width, height());
        context.animate(hover, hovered ? 1 : 0);
        if (hovered && context.theme.descriptions) context.tooltip(Lang.tr(setting.name), Lang.tr(setting.description));

        draw(context, context.renderer);
    }

    protected abstract void draw(GuiContext context, Renderer2D r);

    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        return false;
    }

    public void mouseReleased(float mouseX, float mouseY, int button) {
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        return false;
    }

    public boolean keyPressed(int key) {
        return false;
    }

    public boolean charTyped(int codepoint) {
        return false;
    }

    public boolean isCapturingKeys() {
        return false;
    }

    public void cancelInput() {
    }

    public boolean contains(float mouseX, float mouseY) {
        return isOver(mouseX, mouseY);
    }

    protected boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    protected void label(Renderer2D r, float labelX, float centerY, float active) {
        int color = Color.lerp(Theme.LABEL, Theme.TEXT, Math.max(active, hover.get() * 0.45f));
        r.text(Theme.REGULAR, Lang.tr(setting.name), labelX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, color);
    }
}
