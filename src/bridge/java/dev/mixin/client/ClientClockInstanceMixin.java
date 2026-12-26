package dev.mixin.client;

import dev.features.visuals.world.CustomTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.ClientClockManager$ClientClockInstance")
public abstract class ClientClockInstanceMixin {
    @Inject(method = "totalTicks", at = @At("RETURN"), cancellable = true)
    private void onTotalTicks(CallbackInfoReturnable<Long> cir) {
        if (CustomTime.active()) cir.setReturnValue(CustomTime.ticks(cir.getReturnValueJ()));
    }

    @Inject(method = "partialTick", at = @At("RETURN"), cancellable = true)
    private void onPartialTick(CallbackInfoReturnable<Float> cir) {
        if (CustomTime.active()) cir.setReturnValue(0f);
    }
}
