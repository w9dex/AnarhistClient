package dev.mixin.optimization.shapes;

import dev.optimization.BoxShape;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(VoxelShape.class)
public abstract class UnitMoveMixin {
    @Shadow
    @Final
    protected DiscreteVoxelShape shape;

    @Shadow
    protected abstract double get(Direction.Axis axis, int index);

    @Inject(method = "move(DDD)Lnet/minecraft/world/phys/shapes/VoxelShape;", at = @At("HEAD"), cancellable = true)
    private void ruhtles$moveUnitBox(double dx, double dy, double dz, CallbackInfoReturnable<VoxelShape> cir) {
        if (shape.getXSize() != 1 || shape.getYSize() != 1 || shape.getZSize() != 1 || shape.isEmpty()) {
            return;
        }
        cir.setReturnValue(new BoxShape(shape,
                get(Direction.Axis.X, 0) + dx, get(Direction.Axis.Y, 0) + dy, get(Direction.Axis.Z, 0) + dz,
                get(Direction.Axis.X, 1) + dx, get(Direction.Axis.Y, 1) + dy, get(Direction.Axis.Z, 1) + dz));
    }
}
