package dev.features.visuals.esp;

import dev.features.visuals.world.Shader;
import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.game.entity.Friends;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class Glow extends Module {
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/glow_params.png");

    private final ColorSetting color = add(new ColorSetting("Glow Color", "", 0xFFFFFFFF));
    private final ColorSetting friendColor = add(new ColorSetting("Glow Friend Color", "", 0xFF6CFF8A));
    private final ColorSetting hostileColor = add(new ColorSetting("Glow Hostile Color", "", 0xFFFF5A5A));
    private final NumberSetting strength = add(new NumberSetting("Glow Strength", "How bright the glow is", 1, 0.1, 2, 0.05));
    private final NumberSetting radius = add(new NumberSetting("Glow Radius", "How far the glow reaches", 0.6, 0, 1, 0.05));
    private final NumberSetting fill = add(new NumberSetting("Glow Fill", "How much the body is filled with its color", 0.15, 0, 1, 0.05));
    private final NumberSetting edge = add(new NumberSetting("Glow Edge", "How bright the sharp line on the silhouette is", 0.85, 0, 1, 0.05));

    private static volatile Glow instance;
    public static java.util.function.BooleanSupplier active = () -> false;
    public static java.util.function.Predicate<Entity> wants = entity -> false;
    private @Nullable DynamicTexture params;

    public Glow() {
        super("Glow", "Shader ESP: a strong glow around players, through walls", Category.RENDER);
        instance = this;
    }

    public static int color(Entity entity) {
        Glow module = instance;
        if (module == null || !active.getAsBoolean() || !(entity instanceof LivingEntity) || entity.isInvisible()) return 0;
        Minecraft mc = Minecraft.getInstance();
        if (!wants.test(entity)) return 0;
        if (entity == mc.player) return Color.withAlpha(module.color.getColor(), 255);
        if (entity instanceof Player player) {
            int c = Friends.isFriend(player.getGameProfile().name()) ? module.friendColor.getColor() : module.color.getColor();
            return Color.withAlpha(c, 255);
        }
        if (entity instanceof Enemy) return Color.withAlpha(module.hostileColor.getColor(), 255);
        return Color.withAlpha(module.color.getColor(), 255);
    }

    public int previewColor() {
        return Color.withAlpha(color.getColor(), 255);
    }

    public static void ensureParams() {
        Glow module = instance;
        if (module != null) module.update();
    }

    private static float[] override;
    private static long overrideAt;

    public static void overrideParams(float strength, float radius, float fill, float edge) {
        override = new float[] { strength, radius, fill, edge };
        overrideAt = System.currentTimeMillis();
    }

    public void update() {
        Minecraft mc = Minecraft.getInstance();
        if (params == null) params = new DynamicTexture(() -> "ruhtles glow params", 4, 1, true);
        AbstractTexture registered = mc.getTextureManager().getTexture(PARAMS);
        if (registered != params) mc.getTextureManager().register(PARAMS, params);
        NativeImage pixels = params.getPixels();
        float[] o = override != null && System.currentTimeMillis() - overrideAt < 250 ? override : null;
        int value = o != null ? argb(o[0] / 2, o[1], o[2], o[3])
            : argb(strength.getFloat() / 2, radius.getFloat(), fill.getFloat(), edge.getFloat());
        if (uploaded && registered == params && value == lastValue) return;
        pixels.setPixel(0, 0, value);
        params.upload();
        lastValue = value;
        uploaded = true;
    }

    private int lastValue;
    private boolean uploaded;

    private static int argb(float r, float g, float b, float a) {
        return (channel(a) << 24) | (channel(r) << 16) | (channel(g) << 8) | channel(b);
    }

    private static int channel(float value) {
        return Math.clamp(Math.round(value * 255), 0, 255);
    }
}
