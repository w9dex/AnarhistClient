package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.boot.Ruhtles;
import dev.core.event.entity.player.PlayerMoveEvent;
import dev.core.event.entity.player.PlayerTickEvent;
import dev.core.event.entity.player.SendMovementPacketsEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void onTick(CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(PlayerTickEvent.get());
    }

    @WrapMethod(method = "move")
    private void onMove(MoverType moverType, Vec3 delta, Operation<Void> original) {
        if (!Ruhtles.EVENT_BUS.isListening(PlayerMoveEvent.class)) {
            original.call(moverType, delta);
            return;
        }
        original.call(moverType, Ruhtles.EVENT_BUS.post(PlayerMoveEvent.get(moverType, delta)).movement);
    }

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void onPreSendPosition(CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(SendMovementPacketsEvent.Pre.get());
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void onPostSendPosition(CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(SendMovementPacketsEvent.Post.get());
    }

    @Inject(method = "moveTowardsClosestSpace", at = @At("HEAD"), cancellable = true)
    private void onMoveTowardsClosestSpace(double x, double z, CallbackInfo ci) {
        if (dev.features.player.NoPush.cancelsBlockPush()) ci.cancel();
    }
}
