package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import asura.client.util.CameraHolder;
import net.minecraft.client.Camera;

@Mixin(Camera.class)
public abstract class CameraHolderMixin {
	@Inject(method = "alignWithEntity", at = @At("TAIL"), require = 0)
	private void asura$capture(CallbackInfo ci) {
		CameraHolder.camera = (Camera) (Object) this;
	}
}
