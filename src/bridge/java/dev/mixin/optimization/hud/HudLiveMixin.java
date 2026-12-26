package dev.mixin.optimization.hud;

import dev.optimization.HudCache;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudLiveMixin {
    @Inject(method = { "extractCameraOverlays", "extractCrosshair" }, at = @At("HEAD"), cancellable = true)
    private void ruhtles$drawnEveryFrame(CallbackInfo ci) {
        if (HudCache.live()) ci.cancel();
    }
}
