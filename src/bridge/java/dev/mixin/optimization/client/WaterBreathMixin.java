package dev.mixin.optimization.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.animal.AgeableWaterCreature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AgeableWaterCreature.class)
public abstract class WaterBreathMixin {
    @WrapWithCondition(method = "baseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/AgeableWaterCreature;handleAirSupply(I)V"))
    private boolean ruhtles$breatheOnServer(AgeableWaterCreature creature, int airSupply) {
        return !creature.level().isClientSide();
    }
}
