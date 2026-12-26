package dev.features.visuals.hit;

import dev.core.event.game.TickEvent;
import dev.core.event.render.Render3DEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.InkDrops;
import dev.gfx.world.JapanFx;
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
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

public class DamageInk extends Module {
    private static final int PAPER = 0xFFF1E7D0;
    private static final int VERMILION = 0xFFD8323C;

    private final BooleanSetting drops = add(new BooleanSetting("Ink Drops", "Drops of ink fly off the brush", true));
    private final BooleanSetting all = add(new BooleanSetting("All Damage", "Also damage you did not deal", false));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 2, 0.05));

    private record Stroke(Vec3 position, String text, boolean crit, long start, long seed, double side) {
    }

    private final List<Stroke> strokes = new ArrayList<>();
    private final Map<Integer, Float> health = new HashMap<>();
    private final InkDrops ink = new InkDrops();

    public DamageInk() {
        super("DamageInk", "Damage numbers written in ink on brush strokes of paper", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        strokes.clear();
        health.clear();
        ink.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Map<Integer, Float> seen = new HashMap<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living == mc.player || living.distanceToSqr(mc.player) > 48 * 48) continue;
            float now = dev.features.visuals.esp.ScoreboardHealth.health(living);
            seen.put(living.getId(), now);
            Float before = health.get(living.getId());
            if (before == null || now >= before - 0.01f) continue;
            if (!all.isEnabled() && !CombatMemory.get().wasHitRecently(living)) continue;
            float damage = before - now;
            boolean crit = CombatMemory.get().lastAttackCrit() && CombatMemory.get().wasHitRecently(living);
            ThreadLocalRandom random = ThreadLocalRandom.current();
            double side = random.nextBoolean() ? 1 : -1;
            Vec3 at = living.position().add(0, living.getBbHeight() * (0.65 + random.nextDouble() * 0.3), 0);
            String text = damage >= 10 ? String.format(Locale.ROOT, "%.0f", damage) : String.format(Locale.ROOT, "%.1f", damage);
            strokes.add(new Stroke(at, text, crit, System.currentTimeMillis(), random.nextLong(), side));
            if (drops.isEnabled()) {
                Vec3 look = mc.player.getLookAngle();
                Vec3 right = look.cross(JapanFx.UP);
                right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
                ink.burst(at, right.scale(side), crit ? 16 : 9, crit ? 3.5 : 2.5, false, crit ? 0xFF7A0E16 : InkDrops.INK);
            }
        }
        health.clear();
        health.putAll(seen);
    }

    private Vec3 placed(Stroke stroke, Vec3 camera, float t) {
        Vec3[] axes = JapanFx.billboard(camera, stroke.position);
        float rise = (float) (1 - Math.pow(1 - Math.min(1, t / 1.3f), 3)) * 0.45f;
        return stroke.position.add(axes[0].scale(stroke.side * 0.55 * scale.get())).add(0, rise, 0);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
        long now = System.currentTimeMillis();
        for (Stroke stroke : strokes) {
            float t = (now - stroke.start) / 1000f;
            if (t > 1.3f || t < 0.08f) continue;
            float alpha = t < 0.95f ? 1 : 1 - (t - 0.95f) / 0.35f;
            float pop = t < 0.2f ? 1.35f - 0.35f * (t - 0.08f) / 0.12f : 1;
            Vec3 at = placed(stroke, camera, t).add(0, -0.06 * scale.get(), 0);
            int color = Color.withAlpha(stroke.crit ? 0xFFB3121E : 0xFF140C0C, Math.clamp(alpha, 0, 1));
            Gizmos.billboardText(stroke.text, at, new TextGizmo.Style(color, (stroke.crit ? 0.55f : 0.42f) * pop * scale.getFloat(), OptionalDouble.empty()));
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        Vec3 camera = event.world.camera();
        World3D.Mesh paper = event.world.mesh(World3D.Layer.FILL);
        for (Iterator<Stroke> iterator = strokes.iterator(); iterator.hasNext(); ) {
            Stroke stroke = iterator.next();
            float t = (now - stroke.start) / 1000f;
            if (t > 1.3f) {
                iterator.remove();
                continue;
            }
            float sweep = 1 - (1 - Math.min(1, t / 0.16f)) * (1 - Math.min(1, t / 0.16f));
            float alpha = t < 0.95f ? 0.92f : 0.92f * (1 - (t - 0.95f) / 0.35f);
            Vec3 center = placed(stroke, camera, t);
            Vec3[] axes = JapanFx.billboard(camera, center);
            double s = scale.get() * (stroke.crit ? 1.25 : 1);
            drawStroke(paper, center, axes[0], axes[1], 0.62 * s * sweep, 0.17 * s, Color.withAlpha(PAPER, alpha), stroke.seed, stroke.side);
            if (stroke.crit) {
                Vec3 seal = center.add(axes[0].scale(0.36 * s * stroke.side)).add(axes[1].scale(0.08 * s));
                double h = 0.06 * s * Math.min(1, t / 0.25f);
                int red = Color.withAlpha(VERMILION, alpha);
                paper.quad(seal.add(axes[0].scale(-h)).add(axes[1].scale(-h)), red, seal.add(axes[0].scale(h)).add(axes[1].scale(-h)), red,
                    seal.add(axes[0].scale(h)).add(axes[1].scale(h)), red, seal.add(axes[0].scale(-h)).add(axes[1].scale(h)), red);
            }
        }
        paper.submit();
        ink.render(event.world);
    }

    private static void drawStroke(World3D.Mesh mesh, Vec3 center, Vec3 right, Vec3 up, double length, double height, int color, long seed, double side) {
        Random random = new Random(seed);
        int steps = 14;
        Vec3 start = center.subtract(right.scale(length / 2 * side));
        Vec3 previousTop = null;
        Vec3 previousBottom = null;
        for (int i = 0; i <= steps; i++) {
            double s = (double) i / steps;
            double press = Math.pow(Math.sin(Math.PI * Math.min(1, 0.15 + s * 0.9)), 0.6) * (1 - 0.45 * s);
            double h = height * press * (0.85 + random.nextDouble() * 0.3);
            double bend = Math.sin(s * Math.PI) * height * 0.25;
            Vec3 mid = start.add(right.scale(length * s * side)).add(up.scale(bend));
            Vec3 top = mid.add(up.scale(h / 2 * (0.9 + random.nextDouble() * 0.2)));
            Vec3 bottom = mid.subtract(up.scale(h / 2 * (0.9 + random.nextDouble() * 0.2)));
            if (previousTop != null) {
                int c = Color.withAlpha(color, Color.alpha(color) / 255f * (float) (1 - 0.35 * s));
                mesh.quad(previousBottom, c, bottom, c, top, c, previousTop, c);
            }
            previousTop = top;
            previousBottom = bottom;
        }
    }
}
