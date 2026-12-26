package dev.mixin.optimization.map;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.optimization.MapAtlases;
import dev.optimization.MapSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.MapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiMapMixin {
    @WrapOperation(method = "map", at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;innerBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V"))
    private void ruhtles$atlasUv(GuiGraphicsExtractor graphics, RenderPipeline pipeline, GpuTextureView view, GpuSampler sampler, int x0, int y0, int x1, int y1,
                                 float u0, float u1, float v0, float v1, int color, Operation<Void> original, @Local(argsOnly = true) MapRenderState state) {
        int slot = ((MapSlot) state).ruhtles$slot();
        if (slot >= 0 && MapAtlases.id(slot).equals(state.texture)) {
            u0 = (float) MapAtlases.x(slot) / MapAtlases.SIZE;
            u1 = (float) (MapAtlases.x(slot) + MapAtlases.MAP) / MapAtlases.SIZE;
            v0 = (float) MapAtlases.y(slot) / MapAtlases.SIZE;
            v1 = (float) (MapAtlases.y(slot) + MapAtlases.MAP) / MapAtlases.SIZE;
        }
        original.call(graphics, pipeline, view, sampler, x0, y0, x1, y1, u0, u1, v0, v1, color);
    }
}
