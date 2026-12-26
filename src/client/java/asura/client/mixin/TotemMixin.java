package asura.client.mixin;

import asura.client.modules.impl.render.TotemEffectModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class TotemMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"))
	private void asura$totem(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		// event 35 = totem of undying; the first call comes from the network thread
		if (!mc.isSameThread() || mc.level == null || packet.getEventId() != 35) {
			return;
		}
		if (packet.getEntity(mc.level) instanceof AbstractClientPlayer player && player != mc.player) {
			TotemEffectModule.onTotem(player);
		}
	}
}
