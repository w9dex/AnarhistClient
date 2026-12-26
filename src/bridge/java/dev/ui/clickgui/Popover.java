package dev.ui.clickgui;

import dev.ui.kit.GuiContext;
public interface Popover {
    void render(GuiContext context, float open);

    boolean mouseClicked(float mouseX, float mouseY, int button);

    default void mouseReleased(float mouseX, float mouseY, int button) {
    }

    boolean isOver(float mouseX, float mouseY);

    /** Scrolls the popover content; true if the wheel was consumed. */
    default boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        return false;
    }

    Object owner();
}
