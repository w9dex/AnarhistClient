package dev.features.visuals.world;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.util.List;

public class WorldColor extends Module {
    private final ModeSetting style = add(new ModeSetting("Style", "One color, or a rainbow that slowly goes around", "Static", List.of("Static", "Rainbow")));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFF9B7CFF).visibleWhen(() -> style.is("Static")));
    private final NumberSetting strength = add(new NumberSetting("Strength", "How much of the color the world takes", 0.6, 0.05, 1, 0.05));
    private final MultiModeSetting parts = add(new MultiModeSetting("Parts", "What gets painted",
        List.of("Sky", "Fog", "Clouds", "Sunset", "Light", "Water"), "Sky", "Fog", "Clouds", "Sunset", "Light", "Water"));
    private final dev.core.module.setting.BooleanSetting fogDistance = add(new dev.core.module.setting.BooleanSetting("Fog Distance", "Set where the fog starts and ends", false));
    private final NumberSetting fogStart = add(new NumberSetting("Fog Start", "Blocks from you where the fog begins", 16, 0, 512, 1).visibleWhen(fogDistance::isEnabled));
    private final NumberSetting fogEnd = add(new NumberSetting("Fog End", "Blocks from you where the fog is full", 96, 4, 1024, 1).visibleWhen(fogDistance::isEnabled));

    private static volatile boolean active;
    private static volatile float red;
    private static volatile float green;
    private static volatile float blue;
    private static volatile float amount;
    private static volatile boolean sky;
    private static volatile boolean fog;
    private static volatile boolean clouds;
    private static volatile boolean sunset;
    private static volatile boolean light;
    private static volatile boolean water;
    private static volatile boolean distance;
    private static volatile float fogFrom;
    private static volatile float fogTo;

    private final long start = System.currentTimeMillis();

    public WorldColor() {
        super("WorldColor", "Paints the sky, fog and light of the world", Category.RENDER);
    }

    @Override
    protected void onEnable() {
        update();
    }

    @Override
    protected void onDisable() {
        active = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        update();
    }

    private void update() {
        int target = style.is("Rainbow")
            ? Color.hsv(((System.currentTimeMillis() - start) / 1000f * 0.03f) % 1, 0.6f, 1)
            : color.getColor();
        red = Color.red(target) / 255f;
        green = Color.green(target) / 255f;
        blue = Color.blue(target) / 255f;
        amount = strength.getFloat();
        sky = parts.isEnabled("Sky");
        fog = parts.isEnabled("Fog");
        clouds = parts.isEnabled("Clouds");
        sunset = parts.isEnabled("Sunset");
        light = parts.isEnabled("Light");
        water = parts.isEnabled("Water");
        distance = fogDistance.isEnabled();
        fogFrom = Math.min(fogStart.getFloat(), fogEnd.getFloat() - 1);
        fogTo = fogEnd.getFloat();
        active = true;
    }

    public static Object apply(EnvironmentAttribute<?> attribute, Object value) {
        if (!active || Ruhtles.MODULES == null || !Minecraft.getInstance().isSameThread()) return value;

        if (distance) {
            if (attribute == EnvironmentAttributes.FOG_START_DISTANCE) return fogFrom;
            if (attribute == EnvironmentAttributes.FOG_END_DISTANCE) return fogTo;
            if (attribute == EnvironmentAttributes.SKY_FOG_END_DISTANCE) return fogTo;
            if (attribute == EnvironmentAttributes.CLOUD_FOG_END_DISTANCE) return Math.max(fogTo, 32f);
        }
        if (attribute == EnvironmentAttributes.SKY_COLOR) return sky ? mix(value, amount) : value;
        if (attribute == EnvironmentAttributes.FOG_COLOR) return fog ? mix(value, amount) : value;
        if (attribute == EnvironmentAttributes.WATER_FOG_COLOR) return water ? mix(value, amount) : value;
        if (attribute == EnvironmentAttributes.CLOUD_COLOR) return clouds ? mix(value, amount) : value;
        if (attribute == EnvironmentAttributes.SUNRISE_SUNSET_COLOR) return sunset ? mix(value, amount) : value;
        if (light) {
            if (attribute == EnvironmentAttributes.SKY_LIGHT_COLOR) return mix(value, amount * 0.75f);
            if (attribute == EnvironmentAttributes.BLOCK_LIGHT_TINT) return mix(value, amount * 0.5f);
            if (attribute == EnvironmentAttributes.AMBIENT_LIGHT_COLOR) return mixTo(value, amount, 0.2f);
        }
        return value;
    }

    private static Object mix(Object value, float t) {
        return mixTo(value, t, 1);
    }

    private static Object mixTo(Object value, float t, float brightness) {
        float r = red * brightness;
        float g = green * brightness;
        float b = blue * brightness;
        if (value instanceof Vector3fc v) {
            return new Vector3f(v.x() + (r - v.x()) * t, v.y() + (g - v.y()) * t, v.z() + (b - v.z()) * t);
        }
        if (value instanceof Vector4fc v) {
            return new Vector4f(v.x() + (r - v.x()) * t, v.y() + (g - v.y()) * t, v.z() + (b - v.z()) * t, v.w());
        }
        return value;
    }
}
