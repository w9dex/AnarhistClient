package dev.mixin.client;

import net.minecraft.CrashReport;
import net.minecraft.util.MemoryReserve;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CrashReport.class)
public abstract class FastStartMixin {
    @Inject(method = "preload", at = @At("HEAD"), cancellable = true)
    private static void onPreload(CallbackInfo ci) {
        MemoryReserve.allocate();
        ci.cancel();
    }
}
