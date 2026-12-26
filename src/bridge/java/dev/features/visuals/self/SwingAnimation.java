package dev.features.visuals.self;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import java.util.List;

public class SwingAnimation extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode",
        "How the item swings",
        "Gentle", List.of("Gentle", "Swipe", "Tilted Swipe", "Sway", "Slice", "Old", "Spin", "Stab", "Drop", "Pinwheel", "Uppercut")));
    private final NumberSetting power = add(new NumberSetting("Power", "How far the swing goes", 15, 1, 15, 0.05)
        .visibleWhen(this::tunable));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast the swing is, higher is faster", 2, 1, 10, 1)
        .visibleWhen(this::tunable));
    private final NumberSetting rotation = add(new NumberSetting("Rotation", "The angle the blade is turned to while swiping", 90, -180, 180, 1)
        .visibleWhen(this::swipe));
    private final BooleanSetting reverse = add(new BooleanSetting("Reverse", "Swipes the other way", false)
        .visibleWhen(this::swipe));
    private final BooleanSetting onlyAura = add(new BooleanSetting("Only With Aura", "The swing changes only while AttackAura has a target", false));

    private static volatile SwingAnimation instance;

    public SwingAnimation() {
        super("SwingAnimation", "Other swings of the item in first person", Category.RENDER);
        instance = this;
    }

    private boolean tunable() {
        return true;
    }

    private boolean swipe() {
        return mode.is("Swipe") || mode.is("Tilted Swipe");
    }

    private boolean active() {
        if (!isEnabled()) return false;
        if (!onlyAura.isEnabled()) return true;
        dev.features.combat.aura.AttackAura aura = dev.boot.Ruhtles.MODULES.get(dev.features.combat.aura.AttackAura.class);
        return aura != null && aura.isEnabled() && aura.getTarget() != null;
    }

    public static boolean apply(float animation, PoseStack pose, int invert) {
        SwingAnimation module = instance;
        if (module == null || !module.active()) return false;
        module.white(animation, pose, invert);
        return true;
    }

    public static int swingTicks() {
        SwingAnimation module = instance;
        if (module == null || !module.active() || !module.tunable()) return -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return -1;
        int ticks = Math.max(1, 12 - (int) Math.max(1, Math.min(module.speed.getFloat(), 10)));
        if (net.minecraft.world.effect.MobEffectUtil.hasDigSpeed(mc.player)) {
            ticks -= 1 + net.minecraft.world.effect.MobEffectUtil.getDigSpeedAmplification(mc.player);
        }
        var fatigue = mc.player.getEffect(net.minecraft.world.effect.MobEffects.MINING_FATIGUE);
        if (fatigue != null) ticks += (1 + fatigue.getAmplifier()) * 2;
        return Math.max(1, ticks);
    }

    private void white(float progress, PoseStack pose, int i) {
        float sin1 = Mth.sin(progress * progress * Mth.PI);
        float sin2 = Mth.sin(Mth.sqrt(progress) * Mth.PI);
        float size = 0.1f + 0.9f * Mth.clamp((power.getFloat() - 1) / 14f, 0, 1);
        switch (mode.get()) {
            case "Gentle" -> {
                float g = sin2 * 5;
                pose.rotateDegrees(Axis.XP, g * -18 * size);
                pose.rotateDegrees(Axis.ZP, g * i * 6 * size);
                pose.rotateDegrees(Axis.YP, g * i * -6 * size);
            }
            case "Swipe", "Tilted Swipe" -> {
                boolean tilted = mode.is("Tilted Swipe");
                float swing = (reverse.isEnabled() ? 100 : -100) * size * sin2;
                pose.translate(i * 0.24f, 0.12f, -0.28f);
                pose.rotateDegrees(Axis.YP, i * (tilted ? 85 : 95));
                pose.rotateDegrees(Axis.ZP, i * (tilted ? -30 : -55));
                if (!tilted) pose.rotateDegrees(Axis.YP, sin2 * -5);
                pose.rotateDegrees(Axis.XP, swing + rotation.getFloat());
            }
            case "Sway" -> {
                float s = size * 5;
                pose.translate(i * (0.2f - 0.1f * sin2 * 0.25f * s), 0, -0.2f - 0.2f * sin2 * 0.25f * s);
                pose.rotateDegrees(Axis.XP, 50 - 4 * sin2 * 0.35f * s);
                pose.rotateDegrees(Axis.YP, i * (-60 + 0.6f * s * sin2));
                pose.rotateDegrees(Axis.ZP, i * (110 + 40 * sin2 * 0.2f * s));
            }
            case "Slice" -> {
                pose.translate(i * (0.08f - 0.38f * sin2 * size), (0.1f * sin2 - 0.22f * sin1) * size, -0.2f * sin2 * size);
                pose.rotateDegrees(Axis.YP, i * 50 * sin2 * size);
                pose.rotateDegrees(Axis.ZP, i * -65 * sin2 * size);
                pose.rotateDegrees(Axis.XP, -80 * sin1 * size);
                pose.rotateDegrees(Axis.YP, i * -25 * sin1 * size);
            }
            case "Old" -> {
                pose.translate(0, 0.2f, -1.5f * sin2 / 5);
                pose.rotateDegrees(Axis.YP, 80);
                pose.rotateDegrees(Axis.ZP, -45);
                pose.rotateDegrees(Axis.YP, -10);
                pose.translate(0, 0, -0.4f * sin2);
                pose.rotateDegrees(Axis.XP, sin2 * 100 - sin2 * 180 - 70);
            }
            case "Spin" -> {
                pose.translate(i * -0.2f * sin2 * size, -0.15f * sin2 * size, -0.3f * sin2 * size);
                pose.rotateDegrees(Axis.YP, i * sin2 * 360 * size);
                pose.rotateDegrees(Axis.XP, -45 + sin1 * -60 * size);
                pose.rotateDegrees(Axis.ZP, i * -30);
            }
            case "Stab" -> {
                float stab = Mth.sin(progress * Mth.PI);
                pose.translate(i * -0.1f * stab * size, 0.07f + 0.05f * stab * size, 0.07f - 0.85f * stab * size);
                pose.rotateDegrees(Axis.YP, i * (35 + 15 * stab));
                pose.rotateDegrees(Axis.XP, -20 - 15 * stab * size);
                pose.rotateDegrees(Axis.ZP, i * -10);
            }
            case "Drop" -> {
                pose.translate(i * 0.1f * (1 - sin2) * size, 0.12f + (0.35f * sin1 - 0.45f * sin2) * size, -0.3f * sin2 * size);
                pose.rotateDegrees(Axis.XP, 35 * sin1 * size - 110 * sin2 * size);
                pose.rotateDegrees(Axis.YP, i * (20 - 40 * sin2 * size));
                pose.rotateDegrees(Axis.ZP, i * 25 * sin1 * size);
            }
            case "Pinwheel" -> {
                pose.translate(i * -0.06f, 0.07f, 0.12f);
                pose.rotateDegrees(Axis.ZP, i * sin2 * -180 * size);
                pose.rotateDegrees(Axis.XP, sin1 * -90 * size);
                pose.rotateDegrees(Axis.YP, i * (45 + sin2 * 60 * size));
                pose.translate(0, -0.1f * sin2 * size, -0.2f * sin1 * size);
            }
            default -> {
                pose.translate(i * -0.15f * sin2 * size, -0.08f + 0.5f * sin2 * size, -0.2f * sin2 * size);
                pose.rotateDegrees(Axis.XP, -70 + 90 * sin2 * size);
                pose.rotateDegrees(Axis.YP, i * (50 - 30 * sin2 * size));
                pose.rotateDegrees(Axis.ZP, i * (-40 + 35 * sin2 * size));
            }
        }
    }
}
