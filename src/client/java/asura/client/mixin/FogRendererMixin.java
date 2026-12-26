package asura.client.mixin;

import asura.client.modules.impl.render.AmbienceModule;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void asura$setupFog(CallbackInfoReturnable<FogData> cir) {
		AmbienceModule mod = AmbienceModule.instance();
		if (mod == null || !mod.isFogEnabled()) {
			return;
		}
		int rgb = mod.fogColor.getRgb();
		float dist = mod.fogDistance.getFloat();
		FogData fog = cir.getReturnValue();
		fog.color = new Vector4f(((rgb >> 16) & 0xFF) / 255.0f, ((rgb >> 8) & 0xFF) / 255.0f, (rgb & 0xFF) / 255.0f, 1.0f);
		fog.environmentalStart = Float.MAX_VALUE;
		fog.environmentalEnd = Float.MAX_VALUE;
		fog.renderDistanceStart = 2.0f;
		fog.renderDistanceEnd = dist;
		fog.skyEnd = dist;
		fog.cloudEnd = dist;
	}
}
