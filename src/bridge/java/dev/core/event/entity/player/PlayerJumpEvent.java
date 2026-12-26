package dev.core.event.entity.player;

import dev.core.event.Cancellable;

public class PlayerJumpEvent extends Cancellable {
    private static final PlayerJumpEvent INSTANCE = new PlayerJumpEvent();

    public static PlayerJumpEvent get() {
        INSTANCE.setCancelled(false);
        return INSTANCE;
    }
}
