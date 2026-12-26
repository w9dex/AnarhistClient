package dev.gfx.canvas;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class BlurEffect implements AutoCloseable {
    static final int MAX_ITERATIONS = 8;
    private static final float[] CORNERS = { -1, -1, -1, 1, 1, 1, 1, 1, 1, -1, -1, -1 };

    private final List<TextureTarget> levels = new ArrayList<>();
    private final java.nio.ByteBuffer quad = org.lwjgl.system.MemoryUtil.memAlloc(6 * 24).order(java.nio.ByteOrder.nativeOrder());
    private static final int EDGE = 2;
    private int width;
    private int height;
    private int[] regions = new int[32];
    private int regionCount;

    GpuTextureView process(GpuTextureView source, int sourceWidth, int sourceHeight, int iterations, float offset,
                           float[] areas, int areaCount, float scale, int spread) {
        iterations = Math.clamp(iterations, 1, MAX_ITERATIONS);
        ensureLevels(sourceWidth, sourceHeight, iterations);
        if (regions.length < areaCount * 4) regions = new int[areaCount * 4];
        regionCount = areaCount;
        for (int i = 0; i < areaCount * 4; i += 4) {
            regions[i] = Math.max((int) Math.floor(areas[i] * scale) - spread, 0);
            regions[i + 1] = Math.max(sourceHeight - (int) Math.ceil(areas[i + 3] * scale) - spread, 0);
            regions[i + 2] = Math.min((int) Math.ceil(areas[i + 2] * scale) + spread, sourceWidth);
            regions[i + 3] = Math.min(sourceHeight - (int) Math.floor(areas[i + 1] * scale) + spread, sourceHeight);
        }

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuBufferSlice vertices = fullscreen(encoder, offset);
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        GpuTextureView input = source;
        for (int i = 0; i < iterations; i++) {
            pass(encoder, Pipelines.BLUR_DOWN, input, levels.get(i), i + 1, sampler, vertices);
            input = levels.get(i).getColorTextureView();
        }

        for (int i = iterations - 1; i > 0; i--) {
            pass(encoder, Pipelines.BLUR_UP, levels.get(i).getColorTextureView(), levels.get(i - 1), i, sampler, vertices);
        }

        return levels.getFirst().getColorTextureView();
    }

    private void pass(CommandEncoder encoder, RenderPipeline pipeline, GpuTextureView input, TextureTarget output, int shift, GpuSampler sampler, GpuBufferSlice vertices) {
        try (RenderPass pass = encoder.createRenderPass(() -> "ruhtles blur", output.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            pass.setUniform("Sampler0", input, sampler);
            pass.setVertexBuffer(0, vertices);
            for (int i = 0; i < regionCount * 4; i += 4) {
                int x0 = Math.max((regions[i] >> shift) - EDGE, 0);
                int y0 = Math.max((regions[i + 1] >> shift) - EDGE, 0);
                int x1 = Math.min((regions[i + 2] >> shift) + EDGE + 1, output.width);
                int y1 = Math.min((regions[i + 3] >> shift) + EDGE + 1, output.height);
                if (x1 <= x0 || y1 <= y0) continue;
                pass.enableScissor(x0, y0, x1 - x0, y1 - y0);
                pass.draw(6, 1, 0, 0);
            }
        }
    }

    private GpuBufferSlice fullscreen(CommandEncoder encoder, float offset) {
        java.nio.ByteBuffer data = quad;
        data.clear();
        for (int i = 0; i < 12; i += 2) {
            data.putFloat(CORNERS[i]).putFloat(CORNERS[i + 1]).putFloat(offset).putFloat(0).putFloat(0).putFloat(0);
        }
        data.flip();
        return encoder.transientMemory().uploadGpu(data, 16, GpuBuffer.USAGE_VERTEX);
    }

    private void ensureLevels(int width, int height, int iterations) {
        if (width != this.width || height != this.height) {
            close();
            this.width = width;
            this.height = height;
        }

        for (int i = levels.size(); i < iterations; i++) {
            int levelWidth = Math.max(1, width >> (i + 1));
            int levelHeight = Math.max(1, height >> (i + 1));
            levels.add(new TextureTarget("ruhtles blur " + i, levelWidth, levelHeight, GpuFormat.RGBA8_UNORM, null));
        }
    }

    @Override
    public void close() {
        levels.forEach(TextureTarget::destroyBuffers);
        levels.clear();
    }
}
