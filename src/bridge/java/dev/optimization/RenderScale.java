package dev.optimization;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.features.visuals.world.SkyShader;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;

public final class RenderScale {
    private static final Vector4fc CLEAR = new Vector4f(0, 0, 0, 1);
    private static final float MIN_SCALE = 0.5f;
    private static final float STEP = 0.05f;
    private static final long ADJUST_EVERY_NANOS = 500_000_000L;
    private static final float SLOW_MARGIN = 0.92f;
    private static final float FAST_MARGIN = 1.15f;

    private static float fixed = 1;
    private static boolean dynamic;
    private static int targetFps = 60;
    private static float current = 1;
    private static long lastFrame;
    private static long lastAdjust;
    private static long frames;
    private static long frameNanos;
    private static @Nullable TextureTarget target;
    private static @Nullable GlobalSettingsUniform settings;
    private static @Nullable RenderTarget main;

    private RenderScale() {
    }

    public static void configure(float scale, boolean adaptive, int fps) {
        fixed = Math.clamp(scale, MIN_SCALE, 1);
        dynamic = adaptive;
        targetFps = Math.max(20, fps);
        if (!dynamic) current = fixed;
    }

    public static boolean active() {
        return current < 1 - STEP / 2;
    }

    public static boolean swapped() {
        return main != null;
    }

    public static int scaled(int size) {
        return Math.max(1, Math.round(size * current));
    }

    public static void frame() {
        // Changing the raster grid resamples the still backdrop, making small stars flicker.
        if (!dynamic || SkyShader.hasFixedBackdrop()) {
            current = fixed;
            lastFrame = 0;
            lastAdjust = 0;
            frames = 0;
            frameNanos = 0;
            return;
        }

        long now = System.nanoTime();
        if (lastFrame != 0) {
            frameNanos += now - lastFrame;
            frames++;
        }
        lastFrame = now;
        if (now - lastAdjust < ADJUST_EVERY_NANOS || frames == 0) return;
        double fps = frames * 1.0e9 / frameNanos;
        if (fps < targetFps * SLOW_MARGIN) current = Math.max(MIN_SCALE, current - STEP);
        else if (fps > targetFps * FAST_MARGIN) current = Math.min(fixed < 1 ? 1 : fixed, current + STEP);
        current = Math.round(current / STEP) * STEP;
        lastAdjust = now;
        frames = 0;
        frameNanos = 0;
    }

    public static GlobalSettingsUniform settings() {
        if (settings == null) settings = new GlobalSettingsUniform();
        return settings;
    }

    public static RenderTarget begin(RenderTarget window) {
        int width = scaled(window.width);
        int height = scaled(window.height);
        if (target == null) target = new TextureTarget("ruhtles scaled world", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        else if (target.width != width || target.height != height) target.resize(width, height);
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(target.getColorTexture(), CLEAR, target.getDepthTexture(), 0.0);
        main = window;
        return target;
    }

    public static RenderTarget end() {
        RenderTarget window = main;
        main = null;
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
            .createRenderPass(() -> "ruhtles upscale", window.getColorTextureView(), Optional.empty(), null, OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", target.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
        return window;
    }
}
