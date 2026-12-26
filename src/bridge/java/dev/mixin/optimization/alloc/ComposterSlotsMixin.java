package dev.mixin.optimization.alloc;

import dev.optimization.SharedArrays;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

public final class ComposterSlotsMixin {
    private ComposterSlotsMixin() {
    }

    @Mixin(targets = "net.minecraft.world.level.block.ComposterBlock$EmptyContainer")
    public abstract static class Empty {
        @Overwrite
        public int[] getSlotsForFace(Direction direction) {
            return SharedArrays.NO_SLOTS;
        }
    }

    @Mixin(targets = "net.minecraft.world.level.block.ComposterBlock$InputContainer")
    public abstract static class Input {
        @Overwrite
        public int[] getSlotsForFace(Direction direction) {
            return direction == Direction.UP ? SharedArrays.FIRST_SLOT : SharedArrays.NO_SLOTS;
        }
    }

    @Mixin(targets = "net.minecraft.world.level.block.ComposterBlock$OutputContainer")
    public abstract static class Output {
        @Overwrite
        public int[] getSlotsForFace(Direction direction) {
            return direction == Direction.DOWN ? SharedArrays.FIRST_SLOT : SharedArrays.NO_SLOTS;
        }
    }
}
