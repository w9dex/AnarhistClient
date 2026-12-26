package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.game.net.TpsTracker;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerMixin {
    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 onSwimLookAngle(Vec3 look) {
        if ((Object) this != Minecraft.getInstance().player) return look;

        RotationProcess rotations = RotationProcess.get();
        return rotations.isMovementCorrected() ? rotations.getServerRotation().direction() : look;
    }

    @ModifyArg(method = "getAttackStrengthScale", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(FFF)F"), index = 0)
    private float onAttackStrength(float charge) {
        if ((Object) this != Minecraft.getInstance().player) return charge;
        return charge / TpsTracker.get().syncFactor();
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void onPushedByFluid(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (dev.features.player.NoPush.cancelsFluidPush((Player) (Object) this)) cir.setReturnValue(false);
    }
}
