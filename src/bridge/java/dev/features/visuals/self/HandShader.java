package dev.features.visuals.self;

import dev.core.event.bus.EventHandler;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Pipelines;
import dev.gfx.world.HandFx;
import dev.lib.Color;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HandShader extends Module {
    public static final List<String> STYLES = List.of("Spirit", "Nebula", "Plasma", "Hologram", "None");

    private final ModeSetting style = add(new ModeSetting("Style", "The shader on the arm", "Nebula", STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFC77DFF));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFF6F8BFF));
    private final NumberSetting strength = add(new NumberSetting("Strength", "", 0.85, 0.1, 1, 0.05));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "A soft halo around the hand and what it holds", false));
    private final NumberSetting glowSize = add(new NumberSetting("Glow Size", "", 0.5, 0, 1, 0.05).visibleWhen(this.glow::isEnabled));
    private final NumberSetting glowStrength = add(new NumberSetting("Glow Strength", "", 0.8, 0.1, 1, 0.05).visibleWhen(this.glow::isEnabled));
    private final BooleanSetting blur = add(new BooleanSetting("Blur", "The hand and what it holds turn into frosted glass that shows the blurred world behind", false));
    private final NumberSetting blurAmount = add(new NumberSetting("Blur Amount", "", 0.4, 0, 1, 0.05).visibleWhen(this.blur::isEnabled));

    private static volatile HandShader instance;
    private static final Map<String, RenderType> TYPES = new HashMap<>();

    public HandShader() {
        super("HandShader", "Shaders, glow and blur on your arms in first person", Category.RENDER);
        instance = this;
    }

    public static boolean active() {
        HandShader module = instance;
        return module != null && module.isEnabled() && !module.style.is("None");
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        if (!glow.isEnabled() && !blur.isEnabled()) return;
        HandFx.request(glow.isEnabled(), blur.isEnabled(), glowSize.getFloat(), blurAmount.getFloat(), glowStrength.getFloat(),
            color.getColor() & 0xFFFFFF, color2.getColor() & 0xFFFFFF);
    }

    public static RenderType renderType(Identifier skin) {
        int index = STYLES.indexOf(instance.style.get());
        synchronized (TYPES) {
            return TYPES.computeIfAbsent(index + "|" + skin, key -> {
                var pipeline = index <= 0 ? Pipelines.HAND_GLOW : Pipelines.HAND_STYLES[index - 1];
                return RenderType.create("ruhtles_hand_" + STYLES.get(Math.max(index, 0)).toLowerCase(java.util.Locale.ROOT),
                    RenderSetup.builder(pipeline).withTexture("Sampler0", skin).sortOnUpload().createRenderSetup());
            });
        }
    }

    public static int color() {
        return Color.withAlpha(instance.color.getColor(), 255);
    }

    public static int packedParams() {
        int c = instance.color2.getColor();
        int rgb565 = ((Color.red(c) >> 3) << 11) | ((Color.green(c) >> 2) << 5) | (Color.blue(c) >> 3);
        int power = Math.clamp(Math.round(instance.strength.getFloat() * 255), 0, 255);
        return rgb565 | (power << 16);
    }
}
