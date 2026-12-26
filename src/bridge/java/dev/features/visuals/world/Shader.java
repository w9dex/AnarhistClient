package dev.features.visuals.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class Shader extends Module {
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/params.png");

    private final ModeSetting preset = add(new ModeSetting("Preset",
        "Sakura Dream: pastel light and pink haze. Sumi-e: ink wash on paper. Ukiyo-e: woodblock print. Neon Tokyo: rainy neon night. Yuyake: golden evening with light shafts",
        "Sakura Dream", List.of("Sakura Dream", "Sumi-e", "Ukiyo-e", "Neon Tokyo", "Yuyake")));
    private final ModeSetting quality = add(new ModeSetting("Quality", "More samples look smoother and cost more GPU",
        "High", List.of("Low", "Medium", "High", "Ultra")));
    private final NumberSetting intensity = add(new NumberSetting("Intensity", "How much of the effect is mixed in", 1, 0, 1, 0.05));
    private final NumberSetting bloom = add(new NumberSetting("Bloom", "How much bright things glow", 1, 0, 2, 0.05)
        .visibleWhen(() -> preset.is("Sakura Dream") || preset.is("Neon Tokyo")));
    private final NumberSetting outline = add(new NumberSetting("Outline", "Ink lines or neon edges", 0.8, 0, 1, 0.05)
        .visibleWhen(() -> preset.is("Sumi-e") || preset.is("Ukiyo-e") || preset.is("Neon Tokyo")));
    private final NumberSetting rays = add(new NumberSetting("Light Shafts", "Light falling through the trees", 0.8, 0, 2, 0.05)
        .visibleWhen(() -> preset.is("Yuyake")));
    private final NumberSetting saturation = add(new NumberSetting("Saturation", "", 1, 0, 2, 0.05)
        .visibleWhen(() -> !preset.is("Sumi-e")));
    private final NumberSetting fog = add(new NumberSetting("Atmosphere", "Haze, mist or rain depending on the preset", 0.7, 0, 1, 0.05));
    private final NumberSetting vignette = add(new NumberSetting("Vignette", "Darker corners", 0.6, 0, 1, 0.05));
    private final NumberSetting grain = add(new NumberSetting("Grain", "Film grain", 0.25, 0, 1, 0.05));
    private final NumberSetting chromatic = add(new NumberSetting("Chromatic", "Colors split a little towards the edges", 0.25, 0, 1, 0.05)
        .visibleWhen(() -> !preset.is("Sumi-e") && !preset.is("Ukiyo-e")));

    private @Nullable DynamicTexture params;
    private static volatile @Nullable Identifier active;
    private boolean warned;

    public Shader() {
        super("Shader", "Japanese style shaders over the whole world", Category.RENDER);
    }

    public static @Nullable Identifier activeEffect() {
        return active;
    }

    private Identifier effectId() {
        String name = switch (preset.get()) {
            case "Sumi-e" -> "sumie";
            case "Ukiyo-e" -> "ukiyoe";
            case "Neon Tokyo" -> "neon";
            case "Yuyake" -> "yuyake";
            default -> "sakura";
        };
        return Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, name);
    }

    @Override
    protected void onEnable() {
        warned = false;
    }

    @Override
    protected void onDisable() {
        active = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        writeParams();
        active = effectId();
    }

    public static void reportFailure(Identifier effect) {
        Shader module = Ruhtles.MODULES.get(Shader.class);
        if (module.warned || !module.isEnabled()) return;
        module.warned = true;
        dev.game.ChatUtil.error("Shader " + effect + " could not be compiled, the log has the reason");
    }

    private void writeParams() {
        Minecraft mc = Minecraft.getInstance();
        if (params == null) {
            params = new DynamicTexture(() -> "ruhtles shader params", 16, 1, true);
        }
        AbstractTexture registered = mc.getTextureManager().getTexture(PARAMS);
        if (registered != params) mc.getTextureManager().register(PARAMS, params);

        float q = switch (quality.get()) {
            case "Low" -> 0;
            case "Medium" -> 1 / 3f;
            case "Ultra" -> 1;
            default -> 2 / 3f;
        };
        NativeImage pixels = params.getPixels();
        pixels.setPixel(0, 0, argb(intensity.getFloat(), q, bloom.getFloat() / 2, grain.getFloat()));
        pixels.setPixel(1, 0, argb(vignette.getFloat(), outline.getFloat(), saturation.getFloat() / 2, 0));
        pixels.setPixel(2, 0, argb(chromatic.getFloat(), fog.getFloat(), rays.getFloat() / 2, 0));
        params.upload();
    }

    private static int argb(float r, float g, float b, float a) {
        return (channel(a) << 24) | (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }
}
