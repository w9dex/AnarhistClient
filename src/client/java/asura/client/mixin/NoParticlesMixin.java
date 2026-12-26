package asura.client.mixin;

import asura.client.modules.impl.render.NoRenderModule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.particle.ParticleEngine")
public abstract class NoParticlesMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$hide(CallbackInfoReturnable<Object> ci) {
		if (NoRenderModule.noParticles()) {
			ci.setReturnValue(null);
		}
	}
}
