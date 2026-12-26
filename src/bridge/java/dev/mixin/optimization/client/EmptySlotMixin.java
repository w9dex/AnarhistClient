package dev.mixin.optimization.client;

import dev.optimization.ClientBrains;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MemorySlot.class)
public abstract class EmptySlotMixin<T> {
    @Inject(method = "set(Ljava/lang/Object;J)V", at = @At("HEAD"), cancellable = true)
    private void ruhtles$stayEmpty(T value, long timeToLive, CallbackInfo ci) {
        if ((Object) this == ClientBrains.EMPTY_SLOT) ci.cancel();
    }
}
