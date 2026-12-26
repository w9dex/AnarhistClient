package dev.mixin.optimization.entity;

import dev.optimization.Far;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class FarLayersMixin {
    @Inject(method = "shouldRenderLayers", at = @At("HEAD"), cancellable = true)
    private void ruhtles$farLayers(LivingEntityRenderState state, CallbackInfoReturnable<Boolean> cir) {
        boolean far = state instanceof AvatarRenderState ? Far.playerDetail(state.distanceToCameraSq) : Far.mobDetail(state.distanceToCameraSq);
        if (far) cir.setReturnValue(false);
    }
}
