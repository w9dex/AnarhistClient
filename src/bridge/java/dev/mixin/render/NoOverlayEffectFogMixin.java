package dev.mixin.render;

import dev.features.visuals.screen.NoOverlay;
import dev.features.visuals.screen.NoOverlay.Overlay;
import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.DarknessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.MobEffectFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEffectFogEnvironment.class)
public abstract class NoOverlayEffectFogMixin {
    @Inject(method = "isApplicable", at = @At("HEAD"), cancellable = true)
    private void ruhtles$effectFog(CallbackInfoReturnable<Boolean> cir) {
        Object self = this;
        if (self instanceof BlindnessFogEnvironment && NoOverlay.hides(Overlay.BLINDNESS)
            || self instanceof DarknessFogEnvironment && NoOverlay.hides(Overlay.DARKNESS)) cir.setReturnValue(false);
    }
}
