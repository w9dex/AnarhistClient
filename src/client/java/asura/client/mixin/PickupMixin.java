package asura.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.Minecraft;
import asura.client.modules.impl.display.PickupHudModule;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.world.entity.item.ItemEntity;

@Mixin(ClientPacketListener.class)
public abstract class PickupMixin {
	@Inject(method = "handleTakeItemEntity", at = @At("HEAD"), require = 0)
	private void asura$pickup(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (!mc.isSameThread() || mc.level == null || mc.player == null || packet.getPlayerId() != mc.player.getId()) return;
		if (mc.level.getEntity(packet.getItemId()) instanceof ItemEntity item) {
			PickupHudModule.add(item.getItem(), packet.getAmount());
		}
	}
}
