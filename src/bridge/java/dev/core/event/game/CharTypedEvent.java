package dev.core.event.game;

import dev.core.event.Cancellable;

public class CharTypedEvent extends Cancellable {
    private static final CharTypedEvent INSTANCE = new CharTypedEvent();

    public int codepoint;

    public static CharTypedEvent get(int codepoint) {
        INSTANCE.setCancelled(false);
        INSTANCE.codepoint = codepoint;
        return INSTANCE;
    }
}
