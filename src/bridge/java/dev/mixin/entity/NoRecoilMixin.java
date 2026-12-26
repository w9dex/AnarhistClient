package dev.mixin.entity;

import dev.features.pizza.ragebot.NoRecoil;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class NoRecoilMixin {
    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void beforeMove(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (!dev.core.hide.Hooks.active) return;
        NoRecoil.before();
        dev.features.pizza.logic.CherryCombat.recoil();
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void afterMove(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (!dev.core.hide.Hooks.active) return;
        dev.features.pizza.logic.CherryCombat.recoilAfter();
        NoRecoil.after();
    }

    @Inject(method = "handleRotatePlayer", at = @At("HEAD"))
    private void beforeRotate(ClientboundPlayerRotationPacket packet, CallbackInfo ci) {
        if (!dev.core.hide.Hooks.active) return;
        NoRecoil.before();
        dev.features.pizza.logic.CherryCombat.recoil();
    }

    @Inject(method = "handleRotatePlayer", at = @At("TAIL"))
    private void afterRotate(ClientboundPlayerRotationPacket packet, CallbackInfo ci) {
        if (!dev.core.hide.Hooks.active) return;
        dev.features.pizza.logic.CherryCombat.recoilAfter();
        NoRecoil.after();
    }

    @Inject(method = "handleLookAt", at = @At("HEAD"))
    private void beforeLookAt(ClientboundPlayerLookAtPacket packet, CallbackInfo ci) {
        if (!dev.core.hide.Hooks.active) return;
        NoRecoil.before();
        dev.features.pizza.logic.CherryCombat.recoil();
    }

    @Inject(method = "handleLookAt", at = @At("TAIL"))
    private void afterLookAt(ClientboundPlayerLookAtPacket packet, CallbackInfo ci) {
        if (!dev.core.hide.Hooks.active) return;
        dev.features.pizza.logic.CherryCombat.recoilAfter();
        NoRecoil.after();
    }
}
