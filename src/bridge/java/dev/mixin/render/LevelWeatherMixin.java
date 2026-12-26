package dev.mixin.render;

import dev.features.visuals.world.CustomWeather;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelWeatherMixin {
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void onRainLevel(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (CustomWeather.active() && (Object) this instanceof ClientLevel level && level.canHaveWeather()) cir.setReturnValue(CustomWeather.rain());
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void onThunderLevel(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (CustomWeather.active() && (Object) this instanceof ClientLevel level && level.canHaveWeather()) {
            cir.setReturnValue(CustomWeather.thunder() * CustomWeather.rain());
        }
    }
}
