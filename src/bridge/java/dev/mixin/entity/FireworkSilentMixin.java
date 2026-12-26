package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FireworkRocketEntity.class)
public abstract class FireworkSilentMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 onBoostLook(Vec3 look) {
        FireworkRocketEntityAccessor self = (FireworkRocketEntityAccessor) this;
        if (self.ruhtles$attached() != Minecraft.getInstance().player || !RotationProcess.get().isMovementCorrected()) return look;
        return RotationProcess.get().getServerRotation().direction();
    }
}
