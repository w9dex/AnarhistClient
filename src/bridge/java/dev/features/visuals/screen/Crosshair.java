package dev.features.visuals.screen;

import dev.core.event.render.RenderHudEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Icons;
import dev.ui.kit.Spring;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.ColorFx;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

public class Crosshair extends Module {
    private final ModeSetting type = add(new ModeSetting("Type", "Shuriken: the spinning blades. CS: the crosshair of Counter-Strike with its settings",
        "Shuriken", java.util.List.of("Shuriken", "CS")));
    private final NumberSetting csLength = add(new NumberSetting("Length", "How long the lines are", 3, 0, 15, 0.5).visibleWhen(this::cs));
    private final NumberSetting csThickness = add(new NumberSetting("Thickness", "How thick the lines are", 1, 0.5, 6, 0.5).visibleWhen(this::cs));
    private final NumberSetting csGap = add(new NumberSetting("Gap", "Space between the lines and the middle", 2, -5, 10, 0.5).visibleWhen(this::cs));
    private final BooleanSetting csOutline = add(new BooleanSetting("Outline", "A dark line around the crosshair", true).visibleWhen(this::cs));
    private final NumberSetting csOutlineThickness = add(new NumberSetting("Outline Thickness", "", 1, 0.5, 3, 0.5)
        .visibleWhen(() -> this.cs() && this.csOutline.isEnabled()));
    private final BooleanSetting csDot = add(new BooleanSetting("Center Dot", "A dot in the middle", false).visibleWhen(this::cs));
    private final BooleanSetting csT = add(new BooleanSetting("T Style", "No top line", false).visibleWhen(this::cs));
    private final ColorSetting csColor = add(new ColorSetting("CS Color", "", 0xFF4AFF5A).visibleWhen(this::cs));
    private final NumberSetting csAlpha = add(new NumberSetting("Alpha", "How solid the crosshair is", 1, 0.1, 1, 0.05).visibleWhen(this::cs));
    private final BooleanSetting csDynamic = add(new BooleanSetting("Dynamic", "The lines spread while you move and jump", false).visibleWhen(this::cs));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES)
        .visibleWhen(() -> !this.cs()));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF).visibleWhen(() -> !cs() && (style.is("Static") || style.is("Gradient"))));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFB0CB).visibleWhen(() -> !cs() && style.is("Gradient")));
    private final NumberSetting size = add(new NumberSetting("Size", "", 1, 0.5, 2.5, 0.05).visibleWhen(() -> !this.cs()));
    private final BooleanSetting cooldown = add(new BooleanSetting("Cooldown Ring", "A ring that fills while the attack charges", true).visibleWhen(() -> !this.cs()));

    private boolean cs() {
        return type.is("CS");
    }

    private float spread;

    private void drawCs(dev.gfx.canvas.Renderer2D r, float delta) {
        Minecraft mc = Minecraft.getInstance();
        float cx = r.width() / 2;
        float cy = r.height() / 2;
        float moving = 0;
        if (csDynamic.isEnabled() && mc.player != null) {
            double speed = mc.player.getDeltaMovement().horizontalDistance();
            moving = (float) Math.min(1, speed / 0.25) + (mc.player.onGround() ? 0 : 0.6f);
        }
        spread += (moving * 4 - spread) * (1 - (float) Math.exp(-delta * 14));
        float len = csLength.getFloat();
        float th = csThickness.getFloat();
        float gap = csGap.getFloat() + spread;
        int color = dev.lib.Color.withAlpha(csColor.getColor(), csAlpha.getFloat());
        int dark = dev.lib.Color.withAlpha(0xFF000000, csAlpha.getFloat());
        float o = csOutline.isEnabled() ? csOutlineThickness.getFloat() : 0;
        float[][] lines = {
            { cx - gap - len, cy - th / 2, len, th },
            { cx + gap, cy - th / 2, len, th },
            { cx - th / 2, cy - gap - len, th, len },
            { cx - th / 2, cy + gap, th, len },
        };
        for (int i = 0; i < 4; i++) {
            if (i == 2 && csT.isEnabled()) continue;
            float[] l = lines[i];
            if (l[2] <= 0 || l[3] <= 0) continue;
            if (o > 0) r.rect(l[0] - o, l[1] - o, l[2] + o * 2, l[3] + o * 2, dark);
            r.rect(l[0], l[1], l[2], l[3], color);
        }
        if (csDot.isEnabled()) {
            if (o > 0) r.rect(cx - th / 2 - o, cy - th / 2 - o, th + o * 2, th + o * 2, dark);
            r.rect(cx - th / 2, cy - th / 2, th, th, color);
        }
    }

    private static volatile boolean active;
    private final Animation open = new Animation(0);
    private final Spring spin = new Spring(0);
    private final Animation flash = new Animation(0);
    private float rotation;
    private long seenAttack;
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    public Crosshair() {
        super("Crosshair", "A shuriken crosshair that spins with your hits, or a CS crosshair", Category.RENDER);
    }

    public static boolean active() {
        return active;
    }

    @Override
    protected void onEnable() {
        active = true;
    }

    @Override
    protected void onDisable() {
        active = false;
    }

    @EventHandler
    private void onRender(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) return;
        if (!mc.options.getCameraType().isFirstPerson() || mc.player.isSpectator()) return;

        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float time = (System.currentTimeMillis() - start) / 1000f;
        if (cs()) {
            drawCs(event.renderer, delta);
            return;
        }

        boolean onTarget = mc.crosshairPickEntity instanceof LivingEntity living && living.isAlive() || CombatMemory.get().target() != null;
        float opened = open.update(onTarget ? 1 : 0, delta, 14);
        if (CombatMemory.get().lastAttackAt() != seenAttack) {
            seenAttack = CombatMemory.get().lastAttackAt();
            spin.kick(CombatMemory.get().lastAttackCrit() ? 18 : 11);
            flash.set(1);
        }
        float kick = spin.update(0, delta, 120, 9);
        float flashed = flash.update(0, delta, 6);
        rotation += delta * (20 + 140 * opened) + kick * delta * 60;

        Renderer2D r = event.renderer;
        float cx = r.width() / 2;
        float cy = r.height() / 2;
        float s = size.getFloat() * (1 + flashed * 0.25f);
        int base = Color.withAlpha(ColorFx.color(style, color, color2, 0, time), 255);
        int shadow = 0x88000000;

        r.push();
        r.rotate(rotation, cx, cy);
        float inner = 1.6f * s;
        float tip = (5.2f + 2.6f * opened) * s;
        float wing = 1.9f * s;
        for (int blade = 0; blade < 4; blade++) {
            double a = Math.toRadians(blade * 90);
            float dx = (float) Math.cos(a);
            float dy = (float) Math.sin(a);
            float bx = cx + dx * tip;
            float by = cy + dy * tip;
            float lx = cx + dx * inner - dy * wing;
            float ly = cy + dy * inner + dx * wing;
            float rx = cx + dx * inner * 0.5f + dy * wing * 0.6f;
            float ry = cy + dy * inner * 0.5f - dx * wing * 0.6f;
            for (int pass = 0; pass < 2; pass++) {
                int c = pass == 0 ? shadow : Color.lerp(base, 0xFFFFFFFF, flashed * 0.7f);
                float w = (pass == 0 ? 1.6f : 0.9f) * s;
                r.line(lx, ly, bx, by, w, c);
                r.line(rx, ry, bx, by, w, c);
            }
        }
        r.circleOutline(cx, cy, 1.25f * s, 0.7f * s, Color.lerp(base, 0xFFFFFFFF, flashed));
        r.pop();

        if (flashed > 0.01f) r.circleOutline(cx, cy, (6 + 8 * (1 - flashed)) * s, 0.8f, Color.withAlpha(base, flashed * 0.8f));

        if (cooldown.isEnabled()) {
            float charge = mc.player.getAttackStrengthScale(0);
            if (charge < 0.999f) {
                float ring = 9.5f * s;
                r.circleOutline(cx, cy, ring + 0.6f, 1.2f, 0x40FFFFFF);
                Icons.arc(r, cx, cy, ring, 0, 360 * charge, 1.1f, base);
            }
        }
    }
}
