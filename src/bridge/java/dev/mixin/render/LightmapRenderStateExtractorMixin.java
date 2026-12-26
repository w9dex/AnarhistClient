package dev.mixin.render;

import dev.features.misc.Optimization;
import dev.features.visuals.screen.NoOverlay.Overlay;
import dev.features.visuals.world.FullBright;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LightmapRenderStateExtractor.class)
public abstract class LightmapRenderStateExtractorMixin {
    @Inject(method = "calculateDarknessScale", at = @At("HEAD"), cancellable = true)
    private void ruhtles$skipDarknessLightmap(CallbackInfoReturnable<Float> cir) {
        if (Optimization.skipsCavaOverlay(Overlay.DARKNESS)) cir.setReturnValue(0f);
    }

    @Inject(method = "extract", at = @At("TAIL"))
    private void onExtract(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        FullBright.apply(state);
    }
}
