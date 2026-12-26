package dev.features.visuals.hit;

import dev.core.event.game.WorldChangeEvent;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.render.Render3DEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.SakuraPetals;
import dev.gfx.world.Sparks;
import dev.gfx.world.World3D;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.ThreadLocalRandom;

public class HitParticles extends Module {
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final BooleanSetting slash = add(new BooleanSetting("Slash", "A glowing katana cut across the target", true));
    private final BooleanSetting sparks = add(new BooleanSetting("Sparks", "Hot sparks fly out of the hit", true));
    private final BooleanSetting petals = add(new BooleanSetting("Petals", "Cherry blossom petals burst out", true));
    private final BooleanSetting numbers = add(new BooleanSetting("Damage", "The damage floats up, 会心 on a critical hit", true));
    private final NumberSetting amount = add(new NumberSetting("Amount", "How many sparks and petals", 1, 0.25, 3, 0.05));

    private record Slash(Vec3 center, Vec3 axisA, Vec3 axisB, double radius, long start, boolean crit) {
    }

    private record Popup(Vec3 position, String text, int color, long start, float scale) {
    }

    private final List<Slash> slashes = new ArrayList<>();
    private final List<Popup> popups = new ArrayList<>();
    private Map<Integer, Float> health = new HashMap<>();
    private Map<Integer, Float> healthNext = new HashMap<>();
    private final Sparks sparkSystem = new Sparks();
    private final SakuraPetals sakura = new SakuraPetals();
    private final long start = System.currentTimeMillis();

    public HitParticles() {
        super("HitParticles", "Katana cuts, sparks, petals and damage on every hit", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        slashes.clear();
        popups.clear();
        health.clear();
        sparkSystem.clear();
        sakura.clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    private float time() {
        return (System.currentTimeMillis() - start) / 1000f;
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(event.entity instanceof LivingEntity target)) return;
        boolean crit = CombatMemory.isCrit();
        Vec3 center = target.getBoundingBox().getCenter();
        int base = ColorFx.color(style, color, color2, ThreadLocalRandom.current().nextFloat(), time());
        double scale = Math.max(0.6, target.getBbHeight() * 0.55);

        if (slash.isEnabled()) {
            Vec3 look = mc.player.getLookAngle();
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
            Vec3 up = right.cross(look).normalize();
            double tilt = Math.toRadians(25 + ThreadLocalRandom.current().nextDouble() * 30) * (ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
            Vec3 a = right.scale(Math.cos(tilt)).add(up.scale(Math.sin(tilt)));
            Vec3 b = up.scale(Math.cos(tilt)).subtract(right.scale(Math.sin(tilt)));
            Vec3 front = center.subtract(look.scale(target.getBbWidth() * 0.6));
            long now = System.currentTimeMillis();
            slashes.add(new Slash(front, a, b, scale, now, crit));
            if (crit) slashes.add(new Slash(front, b.scale(-1), a, scale, now + 60, true));
        }
        int count = (int) Math.round((crit ? 26 : 16) * amount.get());
        if (sparks.isEnabled()) sparkSystem.burst(center, count, crit ? 8 : 5.5, base);
        if (petals.isEnabled()) sakura.burst(center, (int) Math.round((crit ? 14 : 8) * amount.get()), 1.4, target.getY());
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Map<Integer, Float> seen = healthNext;
        seen.clear();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living == mc.player) continue;
            if (living.distanceToSqr(mc.player) > 48 * 48) continue;
            float now = dev.features.visuals.esp.ScoreboardHealth.health(living);
            seen.put(living.getId(), now);
            Float before = health.get(living.getId());
            if (before == null || now >= before - 0.01f || !numbers.isEnabled()) continue;
            if (!CombatMemory.get().wasHitRecently(living)) continue;

            float damage = before - now;
            boolean crit = CombatMemory.get().lastAttackCrit();
            Vec3 at = living.position().add(0, living.getBbHeight() + 0.35, 0);
            String text = damage >= 10 ? String.format(Locale.ROOT, "%.0f", damage) : String.format(Locale.ROOT, "%.1f", damage);
            int base = crit ? 0xFFFF4A3D : ColorFx.color(style, color, color2, 0.3f, time());
            popups.add(new Popup(at, text, base, System.currentTimeMillis(), crit ? 0.5f : 0.38f));
            if (crit) popups.add(new Popup(at.add(0, 0.3, 0), "会心", 0xFFFF2A3A, System.currentTimeMillis(), 0.42f));
        }
        healthNext = health;
        health = seen;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        long now = System.currentTimeMillis();
        for (Iterator<Popup> iterator = popups.iterator(); iterator.hasNext(); ) {
            Popup popup = iterator.next();
            float t = (now - popup.start) / 1000f;
            if (t > 1.1f) {
                iterator.remove();
                continue;
            }
            float rise = (float) (1 - Math.pow(1 - Math.min(1, t / 1.1f), 3)) * 0.8f;
            float pop = t < 0.12f ? 1.6f - 0.6f * t / 0.12f : 1;
            float alpha = t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.4f;
            Vec3 at = popup.position.add(Math.sin(t * 6 + popup.start) * 0.03, rise, 0);
            int argb = Color.withAlpha(popup.color, Math.clamp(alpha, 0, 1));
            Gizmos.billboardText(popup.text, at, new TextGizmo.Style(argb, popup.scale * pop, OptionalDouble.empty()));
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        float time = time();
        World3D.Mesh core = event.world.mesh(World3D.Layer.FILL);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        for (Iterator<Slash> iterator = slashes.iterator(); iterator.hasNext(); ) {
            Slash slash = iterator.next();
            float t = (now - slash.start) / 380f;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            if (t < 0) continue;
            drawSlash(core, light, slash, t, time);
        }
        core.submit();
        light.submit();
        sparkSystem.render(event.world);
        sakura.render(event.world, style.is("Sakura") ? 0 : ColorFx.color(style, color, color2, 0.5f, time), style.is("Sakura") ? 0 : 0.45f);
    }

    private void drawSlash(World3D.Mesh core, World3D.Mesh light, Slash slash, float t, float time) {
        float drawn = (float) (1 - Math.pow(1 - Math.min(1, t / 0.3f), 3));
        float fade = t < 0.35f ? 1 : 1 - (t - 0.35f) / 0.65f;
        int segments = 40;
        double arc = Math.toRadians(150);
        double startAngle = -arc / 2;
        double thickness = slash.radius * (slash.crit ? 0.16 : 0.12);
        int base = slash.crit ? 0xFFFF5A4A : ColorFx.color(style, color, color2, 0.2f, time);

        Vec3 previousOuter = null;
        Vec3 previousInner = null;
        Vec3 previousGlowOuter = null;
        Vec3 previousGlowInner = null;
        float previousAlong = 0;
        int steps = Math.max(2, (int) (segments * drawn));
        for (int i = 0; i <= steps; i++) {
            float along = (float) i / segments;
            double angle = startAngle + arc * along;
            double width = thickness * Math.sin(Math.PI * Math.min(1, along / Math.max(drawn, 0.01f)) * 0.98 + 0.02);
            Vec3 direction = slash.axisA.scale(Math.cos(angle)).add(slash.axisB.scale(Math.sin(angle)));
            Vec3 mid = slash.center.add(direction.scale(slash.radius));
            Vec3 outer = mid.add(direction.scale(width / 2));
            Vec3 inner = mid.subtract(direction.scale(width / 2));
            Vec3 glowOuter = mid.add(direction.scale(width * 2.2));
            Vec3 glowInner = mid.subtract(direction.scale(width * 2.2));
            if (previousOuter != null) {
                int white = Color.withAlpha(0xFFFFFFFF, 0.95f * fade);
                core.quad(previousInner, white, inner, white, outer, white, previousOuter, white);
                int glowColor = Color.withAlpha(base, 0.8f * fade);
                int clear = Color.withAlpha(base, 0);
                light.quad(previousInner, glowColor, inner, glowColor, glowInner, clear, previousGlowInner, clear);
                light.quad(previousOuter, glowColor, outer, glowColor, glowOuter, clear, previousGlowOuter, clear);
                light.quad(previousInner, glowColor, inner, glowColor, outer, glowColor, previousOuter, glowColor);
            }
            previousOuter = outer;
            previousInner = inner;
            previousGlowOuter = glowOuter;
            previousGlowInner = glowInner;
            previousAlong = along;
        }
    }
}
