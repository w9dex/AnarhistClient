package dev.mixin.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.features.visuals.world.SeasonGrade;
import dev.gfx.canvas.Pipelines;
import dev.gfx.world.SeasonTerrain;
import dev.gfx.world.WorldFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(ChunkSectionsToRender.class)
public abstract class SeasonTerrainRenderMixin {
    @ModifyArgs(method = "renderLayers", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;render(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;Lcom/mojang/renderpearl/api/pipeline/IndexType;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"))
    private void ruhtles$seasonTerrainLayer(Args args) {
        if (!SeasonGrade.sceneryActive() || !SeasonTerrain.ready() || args.get(4) != null || args.get(5) != null) return;
        ChunkSectionLayer layer = args.get(0);
        if (layer.translucent()) return;

        RenderPass pass = args.get(1);
        var textures = Minecraft.getInstance().getTextureManager();
        var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.setUniform("WorldSampler", textures.getTexture(WorldFx.PARAMS).getTextureView(), nearest);
        pass.setUniform("MaterialsSampler", textures.getTexture(SeasonGrade.MATERIALS).getTextureView(), nearest);
        args.set(4, layer == ChunkSectionLayer.SOLID ? Pipelines.SEASON_SOLID : Pipelines.SEASON_CUTOUT);
        args.set(5, layer == ChunkSectionLayer.SOLID ? Pipelines.SEASON_SOLID_MULTIDRAW : Pipelines.SEASON_CUTOUT_MULTIDRAW);
    }
}
