package dev.mixin.net;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.boot.Ruhtles;
import dev.core.event.entity.player.PlayerDeathEvent;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.SendMessageEvent;
import dev.core.event.packet.PacketEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void onLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(GameJoinedEvent.get());
    }

    @Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
    private void onPlayerCombatKill(ClientboundPlayerCombatKillPacket packet, CallbackInfo ci) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && packet.playerId() == player.getId()) {
            Ruhtles.EVENT_BUS.post(PlayerDeathEvent.get(packet.message()));
        }
    }

    @WrapMethod(method = "sendChat")
    private void onSendChat(String content, Operation<Void> original) {
        SendMessageEvent event = Ruhtles.EVENT_BUS.post(SendMessageEvent.get(content));
        if (!event.isCancelled()) original.call(event.message);
    }

    @WrapOperation(method = "handleBundlePacket", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/Packet;handle(Lnet/minecraft/network/PacketListener;)V"))
    private void onBundleSubPacket(Packet<?> packet, PacketListener listener, Operation<Void> original) {
        if (!dev.game.net.PacketBypass.active() && Ruhtles.EVENT_BUS.isListening(PacketEvent.Receive.class) && Ruhtles.EVENT_BUS.post(new PacketEvent.Receive(packet)).isCancelled()) return;
        original.call(packet, listener);
    }
}
