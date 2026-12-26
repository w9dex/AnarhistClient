package dev.core.event.entity.player;

public class PlayerTickEvent {
    private static final PlayerTickEvent INSTANCE = new PlayerTickEvent();

    public static PlayerTickEvent get() {
        return INSTANCE;
    }
}
