package dev.core.event.world;

import net.minecraft.world.level.ChunkPos;

public class ChunkUnloadEvent {
    private static final ChunkUnloadEvent INSTANCE = new ChunkUnloadEvent();

    public ChunkPos chunkPos;

    public static ChunkUnloadEvent get(ChunkPos chunkPos) {
        INSTANCE.chunkPos = chunkPos;
        return INSTANCE;
    }
}
