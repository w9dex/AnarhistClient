package asura.client.mixin;

import asura.client.modules.impl.render.NoRenderModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.renderer.WeatherEffectRenderer")
public abstract class NoWeatherMixin {
	@Inject(method = {"render", "renderOit"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$hide(CallbackInfo ci) {
		if (NoRenderModule.noWeather()) {
			ci.cancel();
		}
	}
}
