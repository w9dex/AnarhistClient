package dev.mixin.render;

import dev.features.visuals.world.SeasonGrade;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CloudRenderer.class)
public abstract class SeasonalCloudsMixin {
    @Inject(method = { "render", "renderOit" }, at = @At("HEAD"), cancellable = true)
    private void ruhtles$seasonalClouds(CallbackInfo ci) {
        if (SeasonGrade.sceneryActive()) ci.cancel();
    }
}
