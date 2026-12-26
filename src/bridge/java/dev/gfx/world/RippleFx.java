package dev.gfx.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.core.event.render.WorldRenderEvent;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class RippleFx {
    public static final int MAX = 6;
    private static final RippleFx INSTANCE = new RippleFx();
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "ripple");
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/ripple_params.png");

    private static final java.util.function.DoubleUnaryOperator EASE_OUT = t -> 1 - (1 - t) * (1 - t) * (1 - t);

    private record Wave(Vec3 center, long start, float life, double from, double to, float strength, boolean ground,
                        java.util.function.DoubleUnaryOperator growth, float lens) {
    }

    private static final int RING_SAMPLES = 16;
    private static final float NEAR_HIDE = 0.35f;
    private static final float NEAR_FULL = 1.2f;

    private final List<Wave> waves = new ArrayList<>();
    private final float[] point = new float[3];
    private static volatile @Nullable Identifier active;
    private @Nullable DynamicTexture params;

    private RippleFx() {
    }

    public static RippleFx get() {
        return INSTANCE;
    }

    public static @Nullable Identifier activeEffect() {
        return active;
    }

    public void air(Vec3 center, double fromRadius, double toRadius, float seconds, float strength) {
        add(new Wave(center, System.currentTimeMillis(), seconds, fromRadius, toRadius, strength, false, EASE_OUT, 0));
    }

    public void ground(Vec3 center, double fromRadius, double toRadius, float seconds, float strength) {
        ground(center, fromRadius, toRadius, seconds, strength, EASE_OUT, 0);
    }

    public void ground(Vec3 center, double fromRadius, double toRadius, float seconds, float strength, java.util.function.DoubleUnaryOperator growth, float lens) {
        add(new Wave(center, System.currentTimeMillis(), seconds, fromRadius, toRadius, strength, true, growth, lens));
    }

    private void add(Wave wave) {
        synchronized (waves) {
            if (waves.size() >= MAX) waves.removeFirst();
            waves.add(wave);
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        List<Wave> live;
        synchronized (waves) {
            waves.removeIf(w -> (now - w.start) / 1000f > w.life);
            live = new ArrayList<>(waves);
        }
        if (live.isEmpty()) {
            active = null;
            return;
        }
        write(live, now);
        active = EFFECT;
    }

    private void write(List<Wave> live, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (params == null) params = new DynamicTexture(() -> "ruhtles ripple params", MAX * 2, 1, true);
        AbstractTexture registered = mc.getTextureManager().getTexture(PARAMS);
        if (registered != params) mc.getTextureManager().register(PARAMS, params);
        NativeImage pixels = params.getPixels();
        float width = mc.getWindow().getGuiScaledWidth();
        float height = mc.getWindow().getGuiScaledHeight();
        net.minecraft.client.Camera camera = mc.gameRenderer.mainCamera();
        Vec3 look = Vec3.directionFromRotation(camera.xRot(), camera.yRot());
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
        for (int i = 0; i < MAX; i++) {
            pixels.setPixel(i * 2, 0, 0);
            pixels.setPixel(i * 2 + 1, 0, 0);
            if (i >= live.size()) continue;
            Wave wave = live.get(i);
            float t = Math.clamp((now - wave.start) / 1000f / wave.life, 0, 1);
            double radius = wave.from + (wave.to - wave.from) * wave.growth.applyAsDouble(t);
            float centerX;
            float centerY;
            float rx;
            float ry;
            float fade = 1;
            if (wave.ground) {
                float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                float nearest = Float.MAX_VALUE;
                boolean behind = false;
                for (int k = 0; k < RING_SAMPLES; k++) {
                    double angle = Math.PI * 2 * k / RING_SAMPLES;
                    if (!Projector.toScreen(wave.center.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius), point)) {
                        behind = true;
                        break;
                    }
                    nearest = Math.min(nearest, point[2]);
                    minX = Math.min(minX, point[0]);
                    maxX = Math.max(maxX, point[0]);
                    minY = Math.min(minY, point[1]);
                    maxY = Math.max(maxY, point[1]);
                }
                if (behind) continue;
                fade = smoothstep(NEAR_HIDE, NEAR_FULL, nearest);
                centerX = (minX + maxX) / 2;
                centerY = (minY + maxY) / 2;
                rx = (maxX - minX) / 2 / height;
                ry = (maxY - minY) / 2 / height;
            } else {
                if (!Projector.toScreen(wave.center, point)) continue;
                centerX = point[0];
                centerY = point[1];
                fade = smoothstep(NEAR_HIDE, NEAR_FULL, point[2]);
                if (!Projector.toScreen(wave.center.add(right.scale(radius)), point)) continue;
                rx = (float) Math.hypot(point[0] - centerX, point[1] - centerY) / height;
                ry = rx;
            }
            if (rx <= 1.0e-4f) continue;
            fade *= wave.lens > 0 ? 1 - smoothstep(1.0f, 1.25f, Math.max(rx, ry)) : 1 - smoothstep(0.7f, 1.2f, Math.max(rx, ry));
            if (fade <= 0.001f) continue;
            float power = Math.min(1, (1 - t) * (1 - t) * wave.strength) * fade;
            float u = Math.clamp((centerX / width + 1) / 3, 0, 0.9999f);
            float v = Math.clamp((1 - centerY / height + 1) / 3, 0, 0.9999f);
            pixels.setPixel(i * 2, 0, pack(u, v));
            pixels.setPixel(i * 2 + 1, 0, argb(Math.min(1, rx / 1.25f), power, Math.clamp(ry / rx, 0.02f, 1), Math.clamp(wave.lens / 2, 0, 1)));
        }
        params.upload();
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float k = Math.clamp((x - edge0) / (edge1 - edge0), 0, 1);
        return k * k * (3 - 2 * k);
    }

    private static int pack(float u, float v) {
        int u16 = Math.round(u * 255 * 255);
        int v16 = Math.round(v * 255 * 255);
        return ((v16 % 255) << 24) | ((u16 / 255) << 16) | ((u16 % 255) << 8) | (v16 / 255);
    }

    private static int argb(float r, float g, float b, float a) {
        return (channel(a) << 24) | (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }
}
