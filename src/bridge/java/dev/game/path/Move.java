package dev.game.path;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;

public record Move(Type type, BlockPos from, BlockPos to, double cost, List<BlockPos> breaks, @Nullable BlockPos place) {
    public enum Type {
        WALK,
        ASCEND,
        DESCEND,
        DIG_DOWN,
        PILLAR,
        BRIDGE,
        SWIM
    }

    public boolean diagonal() {
        return from.getX() != to.getX() && from.getZ() != to.getZ();
    }
}
