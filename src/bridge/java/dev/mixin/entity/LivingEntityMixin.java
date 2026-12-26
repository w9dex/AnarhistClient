package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.boot.Ruhtles;
import dev.core.event.entity.player.PlayerJumpEvent;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void onJumpFromGround(CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && Ruhtles.EVENT_BUS.post(PlayerJumpEvent.get()).isCancelled()) {
            ci.cancel();
        }
    }

    @ModifyExpressionValue(method = "jumpFromGround", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getYRot()F"))
    private float onJumpYaw(float yaw) {
        return (Object) this == Minecraft.getInstance().player ? RotationProcess.get().getMovementYaw(yaw) : yaw;
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void onPushable(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (dev.gfx.world.BeeBus.isFake((LivingEntity) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void onPickable(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (dev.gfx.world.BeeBus.isEffect((LivingEntity) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
    private void onSwingDuration(net.minecraft.world.item.component.SwingAnimation animation,
                                 org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
        if ((Object) this != Minecraft.getInstance().player) return;
        int ticks = dev.features.visuals.self.SwingAnimation.swingTicks();
        if (ticks > 0) cir.setReturnValue(ticks);
    }
}
