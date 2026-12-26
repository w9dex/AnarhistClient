package dev.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.features.visuals.screen.NoOverlay;
import dev.features.visuals.screen.NoOverlay.Overlay;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class NoOverlayGameRendererMixin {
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void ruhtles$hurtCam(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.HURT_CAM)) ci.cancel();
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;nauseaEffectIntensity:F"))
    private float ruhtles$nauseaWarp(float intensity) {
        return NoOverlay.hides(Overlay.NAUSEA) ? 0 : intensity;
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;portalEffectIntensity:F"))
    private float ruhtles$portalWarp(float intensity) {
        return NoOverlay.hides(Overlay.PORTAL_WARP) ? 0 : intensity;
    }
}
