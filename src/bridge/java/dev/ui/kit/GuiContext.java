package dev.ui.kit;

import dev.ui.clickgui.PopoverHost;
import dev.gfx.canvas.Renderer2D;
import org.jspecify.annotations.Nullable;

public final class GuiContext {
    public Renderer2D renderer;
    public Theme theme;
    public Particles particles;
    public float mouseX;
    public float mouseY;
    public float delta;

    public float screenWidth;
    public float screenHeight;

    public float time;

    public boolean hoverAllowed;

    public @Nullable String tooltipTitle;
    public @Nullable String tooltipText;

    public PopoverHost popovers;

    public boolean isHovered(float x, float y, float width, float height) {
        return hoverAllowed && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public void tooltip(String title, String text) {
        if (text.isEmpty()) return;
        tooltipTitle = title;
        tooltipText = text;
    }

    public float animate(Animation animation, float target) {
        return animation.update(target, delta, theme.speed);
    }

    public float animate(Animation animation, float target, float speedFactor) {
        return animation.update(target, delta, theme.speed * speedFactor);
    }

    public float spring(Spring spring, float target, float stiffness, float damping) {
        float speed = theme.speed / 14;
        return spring.update(target, delta * speed, stiffness, damping);
    }
}
