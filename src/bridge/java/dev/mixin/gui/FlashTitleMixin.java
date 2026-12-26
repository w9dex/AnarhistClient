package dev.mixin.gui;

import dev.features.pizza.visuals.NoCherry;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class FlashTitleMixin {
    @Inject(method = "setTitleText", at = @At("HEAD"), cancellable = true)
    private void flash(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
        if (NoCherry.blocksTitle(packet.text())) ci.cancel();
    }
}
