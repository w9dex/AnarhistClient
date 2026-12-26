package dev.mixin.optimization.entity;

import dev.features.misc.Optimization;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Display.class)
public abstract class HologramCullMixin {
    private static final double REACH = 4;

    @Shadow
    private boolean noCulling;

    @Inject(method = "affectedByCulling", at = @At("HEAD"), cancellable = true)
    private void ruhtles$cullable(CallbackInfoReturnable<Boolean> cir) {
        if (noCulling && Optimization.running()) cir.setReturnValue(true);
    }

    @Inject(method = "getInterpolatedBoundingBox", at = @At("HEAD"), cancellable = true)
    private void ruhtles$box(float partialTicks, CallbackInfoReturnable<AABB> cir) {
        if (!noCulling || !Optimization.running()) return;
        Display display = (Display) (Object) this;
        cir.setReturnValue(new AABB(display.getX() - REACH, display.getY() - REACH, display.getZ() - REACH,
            display.getX() + REACH, display.getY() + REACH, display.getZ() + REACH));
    }
}
