package dev.mixin.optimization.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.StateMemo;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
public abstract class EntityStatePoolMixin {
    @WrapOperation(method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;createRenderState()Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState ruhtles$reuse(EntityRenderer<?, ?> renderer, Operation<EntityRenderState> original, Entity entity, float partialTicks) {
        if (!Optimization.running()) return original.call(renderer);
        StateMemo memo = (StateMemo) entity;
        if (memo.ruhtles$state(renderer) instanceof EntityRenderState reused) return reused;
        EntityRenderState fresh = original.call(renderer);
        memo.ruhtles$state(fresh, renderer);
        return fresh;
    }
}
