package dev.mixin.optimization.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.breeze.Breeze;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Mob.class)
public abstract class MobSoundMixin {
    @ModifyExpressionValue(method = "baseTick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;isAlive()Z", ordinal = 0))
    private boolean ruhtles$soundOnServer(boolean alive) {
        Mob self = (Mob) (Object) this;
        return alive && (!self.level().isClientSide() || self instanceof Breeze);
    }
}
