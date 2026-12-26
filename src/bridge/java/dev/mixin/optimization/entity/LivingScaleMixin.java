package dev.mixin.optimization.entity;

import dev.features.misc.Optimization;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingScaleMixin {
    @Unique
    private long ruhtles$scaleTick = Long.MIN_VALUE;
    @Unique
    private float ruhtles$scale;

    @Inject(method = "getScale", at = @At("HEAD"), cancellable = true)
    private void ruhtles$sameTick(CallbackInfoReturnable<Float> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (ruhtles$scaleTick == self.level().getGameTime() && self.level().isClientSide() && Optimization.running()) cir.setReturnValue(ruhtles$scale);
    }

    @Inject(method = "getScale", at = @At("RETURN"))
    private void ruhtles$remember(CallbackInfoReturnable<Float> cir) {
        ruhtles$scale = cir.getReturnValueF();
        ruhtles$scaleTick = ((LivingEntity) (Object) this).level().getGameTime();
    }
}
