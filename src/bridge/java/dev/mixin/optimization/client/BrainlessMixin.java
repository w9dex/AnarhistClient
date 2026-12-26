package dev.mixin.optimization.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimization.ClientBrains;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class BrainlessMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;makeBrain(Lnet/minecraft/world/entity/ai/Brain$Packed;)Lnet/minecraft/world/entity/ai/Brain;"))
    private Brain<?> ruhtles$noClientBrain(LivingEntity entity, Brain.Packed packed, Operation<Brain<?>> original) {
        return entity.level().isClientSide() ? ClientBrains.EMPTY_BRAIN : original.call(entity, packed);
    }
}
