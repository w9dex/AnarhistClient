package dev.mixin.optimization.entity;

import dev.features.misc.Optimization;
import dev.optimization.RendererMemo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(EntityRenderDispatcher.class)
public abstract class RendererLookupMixin {
    @Shadow
    private Map<EntityType<?>, EntityRenderer<?, ?>> renderers;

    @Inject(method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;", at = @At("HEAD"), cancellable = true)
    private void ruhtles$known(Entity entity, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        if (!Optimization.running() || entity instanceof AbstractClientPlayer) return;
        if (((RendererMemo) entity).ruhtles$renderer(renderers) instanceof EntityRenderer<?, ?> known) cir.setReturnValue(known);
    }

    @Inject(method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;", at = @At("RETURN"))
    private void ruhtles$learn(Entity entity, CallbackInfoReturnable<EntityRenderer<?, ?>> cir) {
        EntityRenderer<?, ?> renderer = cir.getReturnValue();
        if (renderer != null && renderers.get(entity.getType()) == renderer) ((RendererMemo) entity).ruhtles$renderer(renderer, renderers);
    }
}
