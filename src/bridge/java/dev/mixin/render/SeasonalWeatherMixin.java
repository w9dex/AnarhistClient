package dev.mixin.render;

import dev.features.visuals.world.AmbientSeasons;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public abstract class SeasonalWeatherMixin {
    @Inject(method = { "render", "renderOit" }, at = @At("HEAD"), cancellable = true)
    private void ruhtles$showSeasonalWeather(CallbackInfo ci) {
        if (AmbientSeasons.hasCustomWeather()) ci.cancel();
    }
}
