package dev.gfx.world.angel;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class AngelBloom {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "angel_bloom");
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/angel_bloom_params.png");
    private static final long HOLD_MS = 150;

    private static @Nullable DynamicTexture params;
    private static volatile long drivenAt;

    private AngelBloom() {
    }

    public static @Nullable Identifier activeEffect() {
        return params != null && System.currentTimeMillis() - drivenAt < HOLD_MS ? EFFECT : null;
    }

    static void drive(float intensity, float threshold, float radius, float knee) {
        if (intensity <= 0.002f) return;
        Minecraft mc = Minecraft.getInstance();
        if (params == null) {
            params = new DynamicTexture(() -> "ruhtles angel bloom params", 4, 1, true);
            mc.getTextureManager().register(PARAMS, params);
        }
        NativeImage pixels = params.getPixels();
        pixels.setPixel(0, 0, (channel(knee) << 24) | (channel(intensity) << 16) | (channel(threshold) << 8) | channel(radius));
        params.upload();
        drivenAt = System.currentTimeMillis();
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }
}
