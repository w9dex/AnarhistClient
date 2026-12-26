package dev.mixin.optimization.shapes;

import dev.optimization.FullBlockShapes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(Block.class)
public abstract class FullBlockMixin {
    @Overwrite
    public static boolean isShapeFullBlock(VoxelShape shape) {
        return FullBlockShapes.isFull(shape);
    }
}
