package dev.mixin.render;

import dev.features.visuals.screen.NoOverlay;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class NoOverlayCameraMixin {
    @Inject(method = "getMaxZoom", at = @At("HEAD"), cancellable = true)
    private void onMaxZoom(float distance, CallbackInfoReturnable<Float> cir) {
        if (NoOverlay.hides(NoOverlay.Overlay.CAMERA_CLIP)) cir.setReturnValue(distance);
    }
}
