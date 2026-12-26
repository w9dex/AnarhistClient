package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import asura.client.modules.impl.misc.HelperModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;

@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class LockSwapMixin {
	@Inject(method = "send", at = @At("HEAD"), cancellable = true)
	private void asura$lockedSwap(Packet<?> packet, CallbackInfo ci) {
		if (!(packet instanceof ServerboundPlayerActionPacket action)
				|| action.getAction() != ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) return;
		var player = Minecraft.getInstance().player;
		if (player != null && (HelperModule.isLocked(player.getInventory().getSelectedSlot()) || HelperModule.isLocked(40))) ci.cancel();
	}
}
