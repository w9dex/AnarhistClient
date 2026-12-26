package dev.mixin.optimization.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({ Allay.class, CopperGolem.class })
public abstract class BrainWritesMixin {
    @WrapWithCondition(method = { "mobInteract", "<init>" }, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/Brain;setMemory(Lnet/minecraft/world/entity/ai/memory/MemoryModuleType;Ljava/lang/Object;)V"))
    private <U> boolean ruhtles$serverOnly(Brain<?> brain, MemoryModuleType<U> type, @Nullable U value) {
        return !((Entity) (Object) this).level().isClientSide();
    }
}
