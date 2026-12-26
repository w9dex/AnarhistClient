package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import asura.client.modules.impl.misc.HelperModule;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;

@Mixin(MultiPlayerGameMode.class)
public abstract class LockClickMixin {
	@Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
	private void asura$lockedClick(int containerId, int slotId, int button, ContainerInput type, Player player, CallbackInfo ci) {
		if (HelperModule.blocksClick(player.containerMenu, slotId, button, type)) ci.cancel();
	}
}
