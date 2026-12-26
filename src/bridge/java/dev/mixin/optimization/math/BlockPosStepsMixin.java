package dev.mixin.optimization.math;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(BlockPos.class)
public abstract class BlockPosStepsMixin extends Vec3i {
    private BlockPosStepsMixin(int x, int y, int z) {
        super(x, y, z);
    }

    @Overwrite
    @Override
    public BlockPos above() {
        return new BlockPos(getX(), getY() + 1, getZ());
    }

    @Overwrite
    @Override
    public BlockPos above(int steps) {
        return new BlockPos(getX(), getY() + steps, getZ());
    }

    @Overwrite
    @Override
    public BlockPos below() {
        return new BlockPos(getX(), getY() - 1, getZ());
    }

    @Overwrite
    @Override
    public BlockPos below(int steps) {
        return new BlockPos(getX(), getY() - steps, getZ());
    }

    @Overwrite
    @Override
    public BlockPos north() {
        return new BlockPos(getX(), getY(), getZ() - 1);
    }

    @Overwrite
    @Override
    public BlockPos north(int steps) {
        return new BlockPos(getX(), getY(), getZ() - steps);
    }

    @Overwrite
    @Override
    public BlockPos south() {
        return new BlockPos(getX(), getY(), getZ() + 1);
    }

    @Overwrite
    @Override
    public BlockPos south(int steps) {
        return new BlockPos(getX(), getY(), getZ() + steps);
    }

    @Overwrite
    @Override
    public BlockPos west() {
        return new BlockPos(getX() - 1, getY(), getZ());
    }

    @Overwrite
    @Override
    public BlockPos west(int steps) {
        return new BlockPos(getX() - steps, getY(), getZ());
    }

    @Overwrite
    @Override
    public BlockPos east() {
        return new BlockPos(getX() + 1, getY(), getZ());
    }

    @Overwrite
    @Override
    public BlockPos east(int steps) {
        return new BlockPos(getX() + steps, getY(), getZ());
    }
}
