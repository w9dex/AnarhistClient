package dev.mixin.optimization.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.TickMemo;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
public abstract class NameTagMixin {
    @WrapOperation(method = "getNameTag", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getDisplayName()Lnet/minecraft/network/chat/Component;"))
    private Component ruhtles$nameOncePerTick(Entity entity, Operation<Component> original) {
        if (!Optimization.running()) return original.call(entity);
        TickMemo memo = (TickMemo) entity;
        long tick = entity.level().getGameTime();
        if (memo.ruhtles$remembered(tick) instanceof Component name) return name;
        Component name = original.call(entity);
        if (name != null) memo.ruhtles$remember(name, tick);
        return name;
    }
}
