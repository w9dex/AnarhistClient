package dev.mixin.gui;

import dev.features.visuals.screen.NoOverlay;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ToastManager.class)
public abstract class NoOverlayToastMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ruhtles$toasts(CallbackInfo ci) {
        if (NoOverlay.hides(NoOverlay.Overlay.TOASTS)) ci.cancel();
    }
}
