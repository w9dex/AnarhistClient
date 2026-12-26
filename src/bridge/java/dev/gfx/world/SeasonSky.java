package dev.gfx.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.features.visuals.world.SeasonGrade;
import dev.gfx.canvas.Pipelines;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.util.Optional;

public final class SeasonSky {
    private static final int[] INDICES = {
        0, 1, 3, 0, 3, 2, 4, 6, 7, 4, 7, 5,
        0, 4, 5, 0, 5, 1, 2, 3, 7, 2, 7, 6,
        0, 2, 6, 0, 6, 4, 1, 5, 7, 1, 7, 3
    };
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static final Vector4f CLIP = new Vector4f();
    private static TextureTarget volume;

    private SeasonSky() {}

    public static boolean render(RenderTarget target) {
        if (!SeasonGrade.sceneryActive()) return false;
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.mainCamera();
        if (camera.getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return false;
        int width = Math.max(1, (target.width + 1) / 2);
        int height = Math.max(1, (target.height + 1) / 2);
        if (volume == null) {
            volume = new TextureTarget("ruhtles seasonal sky", width, height, GpuFormat.RGBA8_UNORM, null);
        } else if (volume.width != width || volume.height != height) {
            volume.resize(width, height);
        }
        WorldFx.upload(Projector.partialTicks(0));
        var params = mc.getTextureManager().getTexture(WorldFx.PARAMS);
        Projector.skyMatrix(camera, PROJECTION);

        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (var stack = MemoryStack.stackPush()) {
            var mesh = stack.malloc(INDICES.length * 7 * Float.BYTES);
            for (int vertex : INDICES) {
                float x = (vertex & 1) == 0 ? -1 : 1;
                float y = (vertex & 2) == 0 ? -1 : 1;
                float z = (vertex & 4) == 0 ? -1 : 1;
                PROJECTION.transform(CLIP.set(x, y, z, 1));
                mesh.putFloat(CLIP.x).putFloat(CLIP.y).putFloat(CLIP.z).putFloat(CLIP.w);
                mesh.putFloat(x).putFloat(y).putFloat(z);
            }
            var vertices = encoder.transientMemory().uploadGpu(mesh.flip(), 16, GpuBuffer.USAGE_VERTEX);
            try (var pass = encoder.createRenderPass(() -> "ruhtles seasonal sky volume", volume.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.SEASON_SKY));
                pass.setUniform("WorldSampler", params.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.setVertexBuffer(0, vertices);
                pass.draw(INDICES.length, 1, 0, 0);
            }
        }
        try (var pass = encoder.createRenderPass(() -> "ruhtles seasonal sky composite", target.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.SEASON_SKY_COMPOSITE));
            pass.setUniform("InSampler", volume.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
        return true;
    }
}
