package dev.mixin.optimization.item;

import dev.features.misc.Optimization;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class RestingItemMixin {
    private static final int NEVER_DESPAWNS = -32768;

    @Shadow
    private int age;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ruhtles$rest(CallbackInfo ci) {
        if (!Optimization.resting((ItemEntity) (Object) this)) return;
        if (age != NEVER_DESPAWNS) age++;
        ci.cancel();
    }
}
