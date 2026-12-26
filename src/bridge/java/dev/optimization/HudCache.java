package dev.optimization;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.features.misc.Optimization;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;

public final class HudCache {
    private static final int RGB_ONLY = 7;
    private static final long SECOND = 1_000_000_000L;
    private static final double OFF_BELOW = 1.5;
    private static final double ON_ABOVE = 2.0;
    private static final RenderPipeline COMPOSITE = RenderPipeline.builder()
        .withBindGroupLayout(BindGroupLayouts.GLOBALS)
        .withLocation(Identifier.fromNamespaceAndPath("ruhtles", "pipeline/hud_composite"))
        .withVertexShader("core/screenquad")
        .withFragmentShader("core/blit_screen")
        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
        .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA), GpuFormat.RGBA8_UNORM, RGB_ONLY))
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .build();
    private static final Vector4f TRANSPARENT = new Vector4f(0, 0, 0, 0);

    private static @Nullable TextureTarget picture;
    private static @Nullable RenderTarget main;
    private static boolean active;
    private static boolean refresh;
    private static boolean drawing;
    private static boolean live;
    private static long lastRefresh;
    private static long lastFrame;
    private static double frameNs;
    private static boolean worth = true;
    private static long refreshNs = SECOND / 144;
    private static long nextRateCheck;
    private static float sinceRefresh;
    private static boolean spent = true;

    private HudCache() {
    }

    public static void beginFrame(boolean levelShown) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        boolean was = active;
        active = Optimization.running() && worthIt(now) && levelShown && mc.level != null && mc.gui.screen() == null && mc.gui.overlay() == null;
        if (!active) {
            spent = true;
            return;
        }
        main = mc.gameRenderer.mainRenderTarget();
        int width = mc.getWindow().getWidth();
        int height = mc.getWindow().getHeight();
        refresh = !was || picture == null || picture.width != width || picture.height != height || now - lastRefresh >= refreshNs;
        sinceRefresh = (spent ? 0 : sinceRefresh) + mc.getDeltaTracker().getGameTimeDeltaTicks();
        spent = refresh;
        if (!refresh) return;
        lastRefresh = now;
        if (picture == null) picture = new TextureTarget("ruhtles hud", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        else if (picture.width != width || picture.height != height) picture.resize(width, height);
    }

    public static boolean active() {
        return active;
    }

    public static boolean reuse() {
        return active && !refresh;
    }

    public static boolean live() {
        return live;
    }

    public static float delta(float normal) {
        return live ? sinceRefresh : normal;
    }

    public static void extractWithoutLiveParts(Runnable extract) {
        live = true;
        try {
            extract.run();
        } finally {
            live = false;
        }
    }

    public static @Nullable RenderTarget drawInto(RenderTarget requested) {
        return drawing && requested == main ? picture : null;
    }

    public static void draw(Runnable draw) {
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(picture.getColorTexture(), TRANSPARENT, picture.getDepthTexture(), 0.0);
        drawing = true;
        try {
            draw.run();
        } finally {
            drawing = false;
        }
    }

    public static void composite() {
        RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "ruhtles hud composite", target.getColorTextureView(),
            Optional.empty(), target.hasDepth() ? target.getDepthTextureView() : null, OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(COMPOSITE));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", picture.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
    }

    public static long refreshNs(long now) {
        if (now >= nextRateCheck) {
            Monitor monitor = Minecraft.getInstance().getWindow().findBestMonitor();
            int hz = monitor != null ? Math.round(monitor.currentMode().getRefreshRate()) : 144;
            refreshNs = SECOND / Math.max(30, hz);
            nextRateCheck = now + SECOND;
        }
        return refreshNs;
    }

    private static boolean worthIt(long now) {
        long step = now - lastFrame;
        lastFrame = now;
        if (step > 0 && step < SECOND) frameNs = frameNs == 0 ? step : frameNs * 0.95 + step * 0.05;
        refreshNs(now);
        double framesPerRefresh = frameNs == 0 ? ON_ABOVE : refreshNs / frameNs;
        if (worth ? framesPerRefresh < OFF_BELOW : framesPerRefresh > ON_ABOVE) worth = !worth;
        return worth;
    }
}
