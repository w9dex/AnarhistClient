package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import asura.client.modules.impl.misc.HelperModule;
import net.minecraft.client.player.LocalPlayer;

@Mixin(LocalPlayer.class)
public abstract class LockDropMixin {
	@Inject(method = "drop", at = @At("HEAD"), cancellable = true, require = 0)
	private void asura$lockedDrop(boolean all, CallbackInfoReturnable<Boolean> cir) {
		if (HelperModule.isLocked(((LocalPlayer) (Object) this).getInventory().getSelectedSlot())) cir.setReturnValue(false);
	}
}
