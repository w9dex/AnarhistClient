package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @ModifyExpressionValue(method = "moveRelative", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getYRot()F"))
    private float onMoveRelativeYaw(float yaw) {
        return (Object) this == Minecraft.getInstance().player ? RotationProcess.get().getMovementYaw(yaw) : yaw;
    }

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void onTurn(double xo, double yo, CallbackInfo ci) {
        if ((Object) this != Minecraft.getInstance().player || !dev.features.player.FreeCam.active()) return;
        dev.features.player.FreeCam.turn(xo, yo);
        ci.cancel();
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void onPush(Entity other, CallbackInfo ci) {
        if (dev.gfx.world.BeeBus.isFake((Entity) (Object) this) || dev.gfx.world.BeeBus.isFake(other)) ci.cancel();
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void onNoPush(Entity other, CallbackInfo ci) {
        if (dev.features.player.NoPush.cancelsEntityPush((Entity) (Object) this, other)) ci.cancel();
    }

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void onInvisibleTo(net.minecraft.world.entity.player.Player player, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (player == Minecraft.getInstance().player && dev.features.visuals.esp.SeeInvisible.reveals((Entity) (Object) this)) cir.setReturnValue(false);
    }

    @Inject(method = "canBeCollidedWith", at = @At("HEAD"), cancellable = true)
    private void onCollide(Entity other, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (dev.gfx.world.BeeBus.isFake((Entity) (Object) this)) cir.setReturnValue(false);
    }
}
