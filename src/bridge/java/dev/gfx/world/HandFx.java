package dev.gfx.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.gfx.canvas.Pipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class HandFx {
    private static volatile boolean glow;
    private static volatile boolean blur;
    private static volatile float glowSize;
    private static volatile float blurAmount;
    private static volatile float strength;
    private static volatile int colorA;
    private static volatile int colorB;
    private static volatile long requestedAt;

    private static @Nullable TextureTarget scene;
    private static boolean captured;
    private static @Nullable DynamicTexture params;

    private HandFx() {
    }

    public static void request(boolean glow, boolean blur, float glowSize, float blurAmount, float strength, int colorA, int colorB) {
        HandFx.glow = glow;
        HandFx.blur = blur;
        HandFx.glowSize = glowSize;
        HandFx.blurAmount = blurAmount;
        HandFx.strength = strength;
        HandFx.colorA = colorA;
        HandFx.colorB = colorB;
        requestedAt = System.currentTimeMillis();
    }

    public static boolean wanted() {
        return (glow || blur) && System.currentTimeMillis() - requestedAt < 250;
    }

    public static void captureBackground(RenderTarget main) {
        captured = false;
        if (!wanted()) return;
        int width = main.width, height = main.height;
        if (width <= 0 || height <= 0) return;
        if (scene == null || scene.width != width || scene.height != height) {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget("ruhtles hand fx background", width, height, GpuFormat.RGBA8_UNORM, null);
        }
        var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "ruhtles hand fx background", scene.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.HAND_FX_COPY));
            pass.setUniform("Sampler0", main.getColorTextureView(), nearest);
            pass.draw(3, 1, 0, 0);
        }
        captured = true;
    }

    public static void composite(RenderTarget main, GpuTextureView handDepth) {
        if (!captured || !wanted() || scene == null || scene.width != main.width || scene.height != main.height) return;
        captured = false;
        if (params == null) params = new DynamicTexture(() -> "ruhtles hand fx params", 4, 1, false);
        NativeImage pixels = params.getPixels();
        if (pixels == null) return;
        int time = (int) ((System.nanoTime() / 1_000_000L) % 256_000L * 65535L / 256_000L);
        pixels.setPixel(0, 0, colorA | 0xFF000000);
        pixels.setPixel(1, 0, colorB | 0xFF000000);
        pixels.setPixel(2, 0, Math.round(Math.clamp(blurAmount, 0, 1) * 255) << 24 | (glow ? 255 : 0) << 16 | (blur ? 255 : 0) << 8
            | Math.round(Math.clamp(glowSize, 0, 1) * 255));
        pixels.setPixel(3, 0, 0xFF000000 | (time >> 8 & 255) << 16 | (time & 255) << 8 | Math.round(Math.clamp(strength, 0, 1) * 255));
        params.upload();

        var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "ruhtles hand fx", main.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.HAND_FX));
            pass.setUniform("Sampler0", handDepth, nearest);
            pass.setUniform("Sampler1", scene.getColorTextureView(), linear);
            pass.setUniform("Sampler2", params.getTextureView(), nearest);
            pass.draw(3, 1, 0, 0);
        }
    }
}
