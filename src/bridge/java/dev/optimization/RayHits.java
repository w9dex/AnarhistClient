package dev.optimization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class RayHits {
    private RayHits() {
    }

    public static @Nullable BlockHitResult hit(BlockGetter level, ClipContext context, BlockPos pos) {
        BlockState block = level.getBlockState(pos);
        FluidState fluid = level instanceof Level ? block.getFluidState() : level.getFluidState(pos);
        if (block.isAir() && fluid.isEmpty()) {
            return null;
        }
        Vec3 from = context.getFrom();
        Vec3 to = context.getTo();
        BlockHitResult blockHit = level.clipWithInteractionOverride(from, to, pos, context.getBlockShape(block, level, pos), block);
        BlockHitResult fluidHit = fluid.isEmpty() ? null : context.getFluidShape(fluid, level, pos).clip(from, to, pos);
        double blockDistance = blockHit == null ? Double.MAX_VALUE : from.distanceToSqr(blockHit.getLocation());
        double fluidDistance = fluidHit == null ? Double.MAX_VALUE : from.distanceToSqr(fluidHit.getLocation());
        return blockDistance <= fluidDistance ? blockHit : fluidHit;
    }

    public static BlockHitResult miss(ClipContext context) {
        Vec3 delta = context.getFrom().subtract(context.getTo());
        return BlockHitResult.miss(context.getTo(), Direction.getApproximateNearest(delta.x, delta.y, delta.z), BlockPos.containing(context.getTo()));
    }
}
