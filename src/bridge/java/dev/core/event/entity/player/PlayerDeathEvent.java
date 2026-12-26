package dev.core.event.entity.player;

import net.minecraft.network.chat.Component;

public class PlayerDeathEvent {
    private static final PlayerDeathEvent INSTANCE = new PlayerDeathEvent();

    public Component message;

    public static PlayerDeathEvent get(Component message) {
        INSTANCE.message = message;
        return INSTANCE;
    }
}
