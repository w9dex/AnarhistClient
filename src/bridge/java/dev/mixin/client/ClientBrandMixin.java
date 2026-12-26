package dev.mixin.client;

import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ClientBrandRetriever.class, priority = 2000)
public abstract class ClientBrandMixin {
    @Inject(method = "getClientModName", at = @At("RETURN"), cancellable = true)
    private static void ruhtles$spoofBrand(CallbackInfoReturnable<String> cir) {
        if (!dev.core.hide.Hooks.active) return;
        String brand = dev.features.misc.ClientSpoof.brand();
        if (brand != null) cir.setReturnValue(brand);
    }
}
