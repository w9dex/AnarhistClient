package dev.mixin.optimization.shapes;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.CubePointRange;
import net.minecraft.world.phys.shapes.CubeVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CubeVoxelShape.class)
public abstract class CubeCoordsMixin {
    @Unique
    private DoubleList[] ruhtles$coords;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ruhtles$precompute(DiscreteVoxelShape shape, CallbackInfo ci) {
        ruhtles$coords = new DoubleList[]{
                new CubePointRange(shape.getXSize()),
                new CubePointRange(shape.getYSize()),
                new CubePointRange(shape.getZSize())
        };
    }

    @Overwrite
    public DoubleList getCoords(Direction.Axis axis) {
        return ruhtles$coords[axis.ordinal()];
    }
}
