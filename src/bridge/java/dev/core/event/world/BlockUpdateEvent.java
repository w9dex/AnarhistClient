package dev.core.event.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public class BlockUpdateEvent {
    private static final BlockUpdateEvent INSTANCE = new BlockUpdateEvent();

    public BlockPos blockPos;
    public BlockState oldState;
    public BlockState newState;

    public static BlockUpdateEvent get(BlockPos blockPos, BlockState oldState, BlockState newState) {
        INSTANCE.blockPos = blockPos;
        INSTANCE.oldState = oldState;
        INSTANCE.newState = newState;
        return INSTANCE;
    }
}
