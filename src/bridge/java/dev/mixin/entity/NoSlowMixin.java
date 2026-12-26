package dev.mixin.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.movement.NoSlow;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
public abstract class NoSlowMixin {
    @WrapOperation(method = "modifyInput", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean ruhtles$noSlow(LocalPlayer self, Operation<Boolean> original) {
        if (!dev.core.hide.Hooks.active) return original.call(self);
        return original.call(self) && NoSlow.slowed(self);
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "isSlowDueToUsingItem", at = @At("HEAD"), cancellable = true)
    private void ruhtles$noSlowSprint(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        if (!dev.core.hide.Hooks.active) return;
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (self.isUsingItem() && !NoSlow.stopsSprint(self)) cir.setReturnValue(false);
    }
}
