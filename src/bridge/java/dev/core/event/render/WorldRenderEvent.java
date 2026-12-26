package dev.core.event.render;

import dev.gfx.world.World3D;

public class WorldRenderEvent {
    private static final WorldRenderEvent INSTANCE = new WorldRenderEvent();

    public World3D world;
    public float partialTicks;

    public static WorldRenderEvent get(World3D world, float partialTicks) {
        INSTANCE.world = world;
        INSTANCE.partialTicks = partialTicks;
        return INSTANCE;
    }
}
