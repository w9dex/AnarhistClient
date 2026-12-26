package dev.mixin.optimization.boot;

import com.mojang.datafixers.DSL;
import net.minecraft.util.datafix.DataFixers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;
import java.util.concurrent.CompletableFuture;

@Mixin(DataFixers.class)
public abstract class LazyDataFixerMixin {
    @Inject(method = "optimize", at = @At("HEAD"), cancellable = true)
    private static void skipEagerRules(Set<DSL.TypeReference> types, CallbackInfoReturnable<CompletableFuture<?>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(null));
    }
}
