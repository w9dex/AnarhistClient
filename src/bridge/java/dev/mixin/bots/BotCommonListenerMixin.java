package dev.mixin.bots;

import dev.features.bots.BotManager;
import dev.features.bots.BotSession;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Disconnects and server resource packs of bot sessions (Britva ClientCommonPacketListenerImpl patches): a bot losing
 * its connection must not close the world on screen, and a bot's pack request must not reload the client's resources.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class BotCommonListenerMixin {
    @Shadow @Final protected Connection connection;

    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botDisconnect(DisconnectionDetails details, CallbackInfo ci) {
        if (BotManager.get().handleDisconnect((ClientCommonPacketListenerImpl) (Object) this, details)) ci.cancel();
    }

    private boolean ruhtles$botPacks() {
        BotManager manager = BotManager.get();
        BotSession session = manager.sessionOf(connection);
        return session != null && (!session.isPrimary() || session != manager.controlled());
    }

    @Inject(method = "handleResourcePackPush", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botPackPush(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        if (!ruhtles$botPacks()) return;
        connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
        connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DOWNLOADED));
        connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
        ci.cancel();
    }

    @Inject(method = "handleResourcePackPop", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botPackPop(ClientboundResourcePackPopPacket packet, CallbackInfo ci) {
        if (ruhtles$botPacks()) ci.cancel();
    }
}
