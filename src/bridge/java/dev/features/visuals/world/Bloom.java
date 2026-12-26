package dev.features.visuals.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public class Bloom extends Module {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "bloom");
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/bloom_params.png");

    private final NumberSetting intensity = add(new NumberSetting("Intensity", "How strong the glow is", 0.4, 0, 1, 0.02));
    private final NumberSetting threshold = add(new NumberSetting("Threshold", "How bright something must be to glow", 0.55, 0, 1, 0.01));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far the glow spreads", 0.5, 0, 1, 0.02));
    private final NumberSetting knee = add(new NumberSetting("Softness", "How softly the glow fades in around the threshold", 0.5, 0.05, 1, 0.01));

    private static volatile @Nullable Identifier active;
    private @Nullable DynamicTexture params;

    public Bloom() {
        super("Bloom", "A soft glow around bright light, over the whole picture", Category.RENDER);
    }

    public static @Nullable Identifier activeEffect() {
        return active;
    }

    @Override
    protected void onDisable() {
        active = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (params == null) params = new DynamicTexture(() -> "ruhtles bloom params", 4, 1, true);
        AbstractTexture registered = mc.getTextureManager().getTexture(PARAMS);
        if (registered != params) mc.getTextureManager().register(PARAMS, params);
        NativeImage pixels = params.getPixels();
        pixels.setPixel(0, 0, argb(intensity.getFloat(), threshold.getFloat(), radius.getFloat(), knee.getFloat()));
        params.upload();
        active = EFFECT;
    }

    private static int argb(float r, float g, float b, float a) {
        return (channel(a) << 24) | (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }
}
