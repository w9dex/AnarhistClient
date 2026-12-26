package dev.mixin.render;

import dev.features.misc.Optimization;
import dev.features.visuals.screen.NoOverlay.Overlay;
import net.minecraft.client.player.ItemActivation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemActivation.class)
public abstract class ItemActivationMixin {
    @Inject(method = "activate", at = @At("HEAD"), cancellable = true)
    private void ruhtles$skipAnimation(CallbackInfo ci) {
        if (Optimization.skipsCavaOverlay(Overlay.TOTEM)) ci.cancel();
    }
}
