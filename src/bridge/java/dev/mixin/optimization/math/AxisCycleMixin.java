package dev.mixin.optimization.math;

import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

public final class AxisCycleMixin {
    private AxisCycleMixin() {
    }

    @Mixin(targets = "net.minecraft.core.AxisCycle$2")
    public abstract static class Forward {
        @Overwrite
        public Direction.Axis cycle(Direction.Axis axis) {
            int index = axis.ordinal();
            return index == 0 ? Direction.Axis.Y : index == 1 ? Direction.Axis.Z : Direction.Axis.X;
        }
    }

    @Mixin(targets = "net.minecraft.core.AxisCycle$3")
    public abstract static class Backward {
        @Overwrite
        public Direction.Axis cycle(Direction.Axis axis) {
            int index = axis.ordinal();
            return index == 0 ? Direction.Axis.Z : index == 1 ? Direction.Axis.X : Direction.Axis.Y;
        }
    }
}
