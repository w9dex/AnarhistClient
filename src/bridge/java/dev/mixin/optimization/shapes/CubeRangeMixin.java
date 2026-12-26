package dev.mixin.optimization.shapes;

import net.minecraft.world.phys.shapes.CubePointRange;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CubePointRange.class)
public abstract class CubeRangeMixin {
    @Unique
    private double[] ruhtles$points;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ruhtles$precompute(int parts, CallbackInfo ci) {
        double[] points = new double[parts + 1];
        for (int i = 0; i <= parts; i++) {
            points[i] = (double) i / parts;
        }
        ruhtles$points = points;
    }

    @Overwrite
    public double getDouble(int index) {
        return ruhtles$points[index];
    }
}
