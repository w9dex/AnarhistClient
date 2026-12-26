package dev.core.event.game;

import dev.core.event.Cancellable;

public class MouseScrollEvent extends Cancellable {
    private static final MouseScrollEvent INSTANCE = new MouseScrollEvent();

    public double horizontal;
    public double vertical;

    public static MouseScrollEvent get(double horizontal, double vertical) {
        INSTANCE.setCancelled(false);
        INSTANCE.horizontal = horizontal;
        INSTANCE.vertical = vertical;
        return INSTANCE;
    }
}
