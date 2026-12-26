package asura.client.mixin;

import asura.client.modules.impl.render.FreeLookModule;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class FreeLookCameraMixin {
	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	// before the zoom distance is computed, so the camera moves back along the new direction
	@Inject(method = "alignWithEntity",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"), require = 0)
	private void asura$freeLook(CallbackInfo ci) {
		FreeLookModule mod = FreeLookModule.active();
		if (mod != null) {
			setRotation(mod.yaw(), mod.pitch());
		}
	}
}
