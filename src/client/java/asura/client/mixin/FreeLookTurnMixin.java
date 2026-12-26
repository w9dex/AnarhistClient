package asura.client.mixin;

import asura.client.modules.impl.render.FreeLookModule;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class FreeLookTurnMixin {
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$freeLook(double dx, double dy, CallbackInfo ci) {
		FreeLookModule mod = FreeLookModule.active();
		if (mod != null && (Object) this == Minecraft.getInstance().player) {
			mod.look(dx, dy);
			ci.cancel();
		}
	}
}
