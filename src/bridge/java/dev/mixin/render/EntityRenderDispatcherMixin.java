package dev.mixin.render;

import dev.features.visuals.hit.DeathAnimation;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void onShouldRender(Entity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
        if (DeathAnimation.hideEntity(entity) || dev.features.pizza.visuals.NoCherry.hides(entity)) cir.setReturnValue(false);
    }
}
