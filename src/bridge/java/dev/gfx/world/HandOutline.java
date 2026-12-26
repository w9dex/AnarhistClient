package dev.gfx.world;

import dev.gfx.canvas.Pipelines;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;

public final class HandOutline {
    private static volatile int color;
    private static volatile float strength;
    private static volatile long requestedAt;

    private static @Nullable TextureTarget mask;
    private static @Nullable DynamicTexture tint;
    private static int uploadedTint = -1;
    private static boolean drawn;
    private static volatile boolean editing;
    private static volatile float probeX = -1, probeY = -1;
    private static volatile boolean hit;
    private static volatile boolean reading;
    private static @Nullable GpuBuffer probe;
    private static final int PROBE = 5;

    private HandOutline() {
    }

    public static void request(int argb, float strength) {
        color = argb;
        HandOutline.strength = strength;
        requestedAt = System.currentTimeMillis();
    }

    public static void probe(float fx, float fy) {
        probeX = fx;
        probeY = fy;
        editing = true;
        requestedAt = System.currentTimeMillis();
    }

    public static boolean hit() {
        return hit && fresh();
    }

    private static boolean fresh() {
        return System.currentTimeMillis() - requestedAt < 250;
    }

    public static boolean wanted() {
        return strength > 0.01f && fresh();
    }

    public static void drawMask(FeatureRenderDispatcher.PreparedFrame frame, RenderTarget main) {
        drawn = false;
        boolean outline = fresh() && (editing || strength > 0.01f);
        if (!outline) hit = false;
        if (!outline) return;
        int width = main.width, height = main.height;
        if (width <= 0 || height <= 0) return;
        if (mask == null || mask.width != width || mask.height != height) {
            if (mask != null) mask.destroyBuffers();
            mask = new TextureTarget("ruhtles hand outline", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        }
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (RenderPass pass = encoder.createRenderPass(() -> "ruhtles hand outline mask", mask.getColorTextureView(),
                Optional.of(new Vector4f(0, 0, 0, 0)), mask.getDepthTextureView(), OptionalDouble.of(0.0))) {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass, frame);
        }
        drawn = true;
        if (outline) readBack(encoder, width, height);
    }

    private static void readBack(CommandEncoder encoder, int width, int height) {
        if (reading || mask == null || probeX < 0 || probeY < 0) {
            if (probeX < 0) hit = false;
            return;
        }
        int size = Math.min(PROBE, Math.min(width, height));
        int x = Math.clamp(Math.round(probeX * width) - size / 2, 0, width - size);
        int y = Math.clamp(height - 1 - Math.round(probeY * height) - size / 2, 0, height - size);
        if (probe == null) probe = RenderSystem.getDevice().createBuffer(() -> "ruhtles hand probe",
            GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) PROBE * PROBE * 4);
        GpuBuffer buffer = probe;
        int count = size * size;
        reading = true;
        encoder.copyTextureToBuffer(mask.getColorTexture(), buffer, 0L, () -> {
            boolean found = false;
            try (GpuBufferSlice.MappedView view = buffer.map(true, false)) {
                for (int i = 0; i < count && !found; i++) found = (view.data().getInt(i * 4) >>> 24) > 25;
            } finally {
                reading = false;
            }
            hit = found;
        }, 0, x, y, size, size);
    }

    public static void composite(RenderTarget main) {
        boolean was = drawn;
        drawn = false;
        editing = false;
        if (!was || mask == null || !wanted()) return;
        int a = Math.clamp(Math.round((color >>> 24) * Math.min(strength, 1f)), 0, 255);
        int argb = (a << 24) | (color & 0xFFFFFF);
        if (tint == null) tint = new DynamicTexture(() -> "ruhtles hand outline color", 1, 1, false);
        if (argb != uploadedTint) {
            NativeImage pixels = tint.getPixels();
            if (pixels != null) pixels.setPixel(0, 0, argb);
            tint.upload();
            uploadedTint = argb;
        }
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        try (RenderPass pass = encoder.createRenderPass(() -> "ruhtles hand outline", main.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.HAND_OUTLINE));
            pass.setUniform("Sampler0", mask.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("Sampler1", tint.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
    }
}
