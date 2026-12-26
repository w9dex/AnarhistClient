package dev.optimization;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class ParallelStates {
    private static List<BlockState> pending;

    private ParallelStates() {
    }

    public static boolean defer(BlockState state) {
        if (pending == null) return false;
        pending.add(state);
        return true;
    }

    public static void boot() {
        pending = new ArrayList<>(1 << 15);
        List<BlockState> states;
        try {
            Objects.requireNonNull(Blocks.AIR);
        } finally {
            states = pending;
            pending = null;
        }
        states.parallelStream().forEach(BlockState::initCache);
    }
}
