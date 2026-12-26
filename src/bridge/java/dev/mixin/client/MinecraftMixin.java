package dev.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.device.GpuBackend;
import dev.boot.Ruhtles;
import dev.core.event.entity.player.StartAttackEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.phys.HitResult;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow public @Nullable ClientLevel level;
    @Shadow public @Nullable HitResult hitResult;

    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void onShouldGlow(net.minecraft.world.entity.Entity entity, CallbackInfoReturnable<Boolean> cir) {
        boolean ours = dev.features.visuals.esp.Glow.color(entity) != 0 || dev.features.pizza.visuals.CherryESP.chamsColor(entity) != 0
            || dev.features.pizza.visuals.Bomb.chamsColor(entity) != 0;
        if (!cir.getReturnValueZ() && ours) {
            cir.setReturnValue(true);
        } else if (cir.getReturnValueZ() && !ours && entity.isOnFire()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void onStartAttack(CallbackInfoReturnable<Boolean> cir) {
        if (Ruhtles.EVENT_BUS.post(StartAttackEvent.get(hitResult)).isCancelled()) cir.setReturnValue(false);
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void onContinueAttack(boolean down, CallbackInfo ci) {
        if (dev.features.misc.CherryDebug.gunHeld()) {
            Minecraft mc = (Minecraft) (Object) this;
            if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
            ci.cancel();
        }
    }

    @WrapOperation(method = "<init>", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/PreferredGraphicsApi;getBackendsToTry()[Lcom/mojang/renderpearl/api/device/GpuBackend;"))
    private GpuBackend[] forceVulkan(PreferredGraphicsApi preferred, Operation<GpuBackend[]> original) {
        return original.call(PreferredGraphicsApi.VULKAN);
    }


    @Inject(method = "getTickTargetMillis", at = @At("RETURN"), cancellable = true)
    private void onTickTarget(float defaultTickTargetMillis, CallbackInfoReturnable<Float> cir) {
        float speed = dev.game.net.GameTimer.speed();
        if (speed != 1) cir.setReturnValue(cir.getReturnValueF() / speed);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void onPreTick(CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(TickEvent.Pre.get());
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void onPostTick(CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(TickEvent.Post.get());
    }

    @Inject(method = "setLevel", at = @At("TAIL"))
    private void onSetLevel(ClientLevel level, CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(WorldChangeEvent.get());
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
    private void onDisconnect(Screen screen, boolean keepResourcePacks, boolean stopSound, CallbackInfo ci) {
        if (level != null) Ruhtles.EVENT_BUS.post(GameLeftEvent.get());
    }
}
