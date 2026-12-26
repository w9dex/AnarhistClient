package dev.mixin.render;

import dev.features.visuals.esp.Chams;
import dev.gfx.world.ChamsState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void onExtractRenderState(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
        int color = dev.features.visuals.esp.Glow.color(entity);
        if (color != 0) state.outlineColor = color;
        int cherry = dev.features.pizza.visuals.CherryESP.chamsColor(entity);
        if (cherry != 0) state.outlineColor = cherry;
        int bomb = dev.features.pizza.visuals.Bomb.chamsColor(entity);
        if (bomb != 0) state.outlineColor = bomb;
        ((ChamsState) state).ruhtles$setChams(Chams.colorFor(entity));
        if (dev.features.visuals.esp.Nametags.replaces(entity)) state.nameTag = null;
        state.nameTag = dev.features.misc.StreamerMode.filter(state.nameTag);
        dev.features.pizza.visuals.NoCherry.seeThrough(entity, state);
    }
}
