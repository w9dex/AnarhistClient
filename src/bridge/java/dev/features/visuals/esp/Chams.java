package dev.features.visuals.esp;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.lib.Color;
import dev.gfx.canvas.Pipelines;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Chams extends Module {
    private static final int VERMILION = 0xFFE8343F;
    private static final List<String> MODES = List.of("Spirit", "Flat", "Textured", "Glass");

    private final ModeSetting mode = add(new ModeSetting("Chams Mode",
        "Glass: a body of tinted glass with reflections and highlights. Spirit: a ghostly glowing body. Flat: one solid color. Textured: the skin washed in the color", "Glass", MODES));
    private final ModeSetting style = add(new ModeSetting("Chams Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Chams Color", "", 0xFFFF7BAC).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Chams Color 2", "", 0xFF9B6BFF).visibleWhen(() -> style.is("Gradient")));
    private final BooleanSetting visible = add(new BooleanSetting("Chams Visible", "Color the parts in plain sight too", true));
    private final NumberSetting visibleOpacity = add(new NumberSetting("Chams Visible Opacity", "", 0.55, 0.05, 1, 0.05).visibleWhen(visible::isEnabled));
    private final BooleanSetting walls = add(new BooleanSetting("Chams Through Walls", "Show the parts hidden behind blocks", true));
    private final NumberSetting wallsOpacity = add(new NumberSetting("Chams Walls Opacity", "", 0.8, 0.05, 1, 0.05).visibleWhen(walls::isEnabled));
    private final BooleanSetting target = add(new BooleanSetting("Chams Target Color", "Your target burns vermilion and pulses", true));
    private final BooleanSetting hurt = add(new BooleanSetting("Chams Hurt Flash", "Flash red when hit", true));

    private static volatile Chams instance;
    public static java.util.function.BooleanSupplier active = () -> false;
    public static java.util.function.Predicate<Entity> wants = entity -> false;
    @SuppressWarnings("unchecked")
    private static final Map<Identifier, RenderType>[] TYPES = new Map[8];
    private final long start = System.currentTimeMillis();

    public Chams() {
        super("Chams", "Colored models seen through walls", Category.RENDER);
        instance = this;
    }

    public int previewColor() {
        float time = (System.currentTimeMillis() - start) / 1000f;
        return Color.withAlpha(JapanFx.saturate(ColorFx.color(style, color, color2, 0.3f, time), 0.55f), 255);
    }

    public float previewOpacity() {
        return visible.isEnabled() ? visibleOpacity.getFloat() : walls.isEnabled() ? wallsOpacity.getFloat() * 0.6f : 0;
    }

    public static int colorFor(Entity entity) {
        Chams module = instance;
        if (module == null || !active.getAsBoolean() || !(entity instanceof LivingEntity living) || entity instanceof ArmorStand) return 0;
        Minecraft mc = Minecraft.getInstance();
        boolean wanted;
        wanted = wants.test(entity);
        if (!wanted) return 0;

        float time = (System.currentTimeMillis() - module.start) / 1000f;
        int base = ColorFx.color(module.style, module.color, module.color2, (entity.getId() * 0.137f) % 1, time);
        base = JapanFx.saturate(base, 0.55f);
        if (module.target.isEnabled() && CombatMemory.get().target() == living) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(time * 3));
            base = Color.lerp(VERMILION, 0xFFFF7A4A, pulse * 0.5f);
        }
        if (module.hurt.isEnabled() && living.hurtTime > 0) {
            base = Color.lerp(base, 0xFFFF2030, living.hurtTime / 10f);
        }
        return Color.withAlpha(base, 255);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void submit(LivingEntityRenderState state, int chams, Model model, Identifier texture, PoseStack pose, SubmitNodeCollector collector) {
        Chams module = instance;
        if (module == null || !active.getAsBoolean() || chams == 0) return;
        int style = Math.max(0, MODES.indexOf(module.mode.get()));
        if (module.visible.isEnabled()) {
            collector.submitModel(model, state, pose, type(style, false, texture), state.lightCoords, OverlayTexture.NO_OVERLAY,
                Color.withAlpha(chams, module.visibleOpacity.getFloat()), null, 0);
        }
        if (module.walls.isEnabled()) {
            collector.submitModel(model, state, pose, type(style, true, texture), state.lightCoords, OverlayTexture.NO_OVERLAY,
                Color.withAlpha(chams, module.wallsOpacity.getFloat()), null, 0);
        }
    }

    public static void forCustom(LivingEntityRenderState state, Identifier texture, java.util.function.BiConsumer<RenderType, Integer> draw) {
        Chams module = instance;
        int chams = ((dev.gfx.world.ChamsState) state).ruhtles$chams();
        if (module == null || !active.getAsBoolean() || chams == 0) return;
        int style = Math.max(0, MODES.indexOf(module.mode.get()));
        if (module.visible.isEnabled()) draw.accept(type(style, false, texture), Color.withAlpha(chams, module.visibleOpacity.getFloat()));
        if (module.walls.isEnabled()) draw.accept(type(style, true, texture), Color.withAlpha(chams, module.wallsOpacity.getFloat()));
    }

    private static RenderType type(int style, boolean hidden, Identifier texture) {
        int index = style * 2 + (hidden ? 1 : 0);
        synchronized (TYPES) {
            Map<Identifier, RenderType> types = TYPES[index];
            if (types == null) TYPES[index] = types = new HashMap<>();
            return types.computeIfAbsent(texture, t -> RenderType.create("ruhtles_chams_" + index,
                RenderSetup.builder(Pipelines.CHAMS[style][hidden ? 1 : 0]).withTexture("Sampler0", t).sortOnUpload().createRenderSetup()));
        }
    }
}
