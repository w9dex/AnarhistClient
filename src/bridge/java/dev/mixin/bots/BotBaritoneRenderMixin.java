package dev.mixin.bots;

import dev.features.bots.BotBaritone;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Same place Baritone dispatches its render pass (RETURN of LevelRenderer.render): the bots' Baritone instances get it
 * too, one by one inside their own bot context, so their paths show in your view without touching your player.
 */
@Mixin(LevelRenderer.class)
public abstract class BotBaritoneRenderMixin {
    @Inject(method = "render", at = @At("RETURN"))
    private void ruhtles$botPaths(GraphicsResourceAllocator allocator, boolean outline, CameraRenderState camera, GpuBufferSlice fog, Vector4f fogColor,
                                  boolean worldFog, boolean postEffects, CallbackInfo ci) {
        BotBaritone.renderBotPaths(camera);
    }
}
