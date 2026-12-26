package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class ElytraSilentMixin {
    @ModifyExpressionValue(method = "updateFallFlyingMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 onLookAngle(Vec3 look) {
        if ((Object) this != Minecraft.getInstance().player || !RotationProcess.get().isMovementCorrected()) return look;
        return RotationProcess.get().getServerRotation().direction();
    }

    @ModifyExpressionValue(method = "updateFallFlyingMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getXRot()F"))
    private float onXRot(float pitch) {
        if ((Object) this != Minecraft.getInstance().player || !RotationProcess.get().isMovementCorrected()) return pitch;
        return RotationProcess.get().getServerRotation().pitch();
    }
}
