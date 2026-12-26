package dev.mixin.optimization.world;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimization.BoxShape;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockCollisions.class)
public abstract class BoxCollisionMixin {
    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/shapes/Shapes;joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z"))
    private boolean ruhtles$boxOverlap(VoxelShape shape, VoxelShape entity, BooleanOp op, Operation<Boolean> original) {
        if (op == BooleanOp.AND && shape instanceof BoxShape box) {
            int overlap = box.overlaps(entity);
            if (overlap >= 0) {
                return overlap == 1;
            }
        }
        return original.call(shape, entity, op);
    }
}
