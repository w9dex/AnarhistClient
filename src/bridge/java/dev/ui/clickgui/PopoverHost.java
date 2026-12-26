package dev.ui.clickgui;

import org.jspecify.annotations.Nullable;

public interface PopoverHost {
    void toggle(Popover popover);

    void close();

    @Nullable Popover current();

    default boolean isOpen(Object owner) {
        Popover current = current();
        return current != null && current.owner() == owner;
    }
}
