package dev.mixin.bots;

import dev.features.bots.BotManager;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A bot dropped during configuration must not unload the server resource pack of the main account. */
@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class BotConfigListenerMixin {
    @Inject(method = "onDisconnect", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botDisconnect(DisconnectionDetails details, CallbackInfo ci) {
        if (BotManager.get().handleDisconnect((ClientConfigurationPacketListenerImpl) (Object) this, details)) ci.cancel();
    }
}
