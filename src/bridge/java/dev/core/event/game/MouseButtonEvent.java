package dev.core.event.game;

import dev.core.event.Cancellable;

public class MouseButtonEvent extends Cancellable {
    private static final MouseButtonEvent INSTANCE = new MouseButtonEvent();

    public int button;
    public int modifiers;
    public KeyAction action;

    public static MouseButtonEvent get(int button, int modifiers, KeyAction action) {
        INSTANCE.setCancelled(false);
        INSTANCE.button = button;
        INSTANCE.modifiers = modifiers;
        INSTANCE.action = action;
        return INSTANCE;
    }
}
