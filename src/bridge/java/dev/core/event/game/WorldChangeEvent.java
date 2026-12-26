package dev.core.event.game;

public class WorldChangeEvent {
    private static final WorldChangeEvent INSTANCE = new WorldChangeEvent();

    public static WorldChangeEvent get() {
        return INSTANCE;
    }
}
