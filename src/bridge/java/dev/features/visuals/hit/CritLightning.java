package dev.features.visuals.hit;

import dev.features.visuals.world.DynamicLights;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.combat.CombatMemory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class CritLightning extends Module {
    private final ColorSetting color = add(new ColorSetting("Color", "The color of the glow around the bolt", 0xFF8AB8FF));
    private final NumberSetting height = add(new NumberSetting("Height", "How high above the target the bolt starts", 4, 1.5, 10, 0.5));
    private final NumberSetting branches = add(new NumberSetting("Branches", "How much the bolt splits", 3, 0, 8, 1));
    private final NumberSetting duration = add(new NumberSetting("Duration", "How long the strike lasts, in seconds", 0.35, 0.1, 1, 0.05));
    private final NumberSetting thickness = add(new NumberSetting("Thickness", "How thick the bolt is", 1, 0.3, 3, 0.05));
    private final BooleanSetting light = add(new BooleanSetting("Light", "The strike lights up the place", true));
    private final BooleanSetting always = add(new BooleanSetting("Every Hit", "A bolt on every hit, not only critical ones", false));

    private record Bolt(List<Vec3[]> segments, List<Float> widths, Vec3 ground, long start, long seed) {
    }

    private record Spark(Vec3 from, Vec3 velocity) {
    }

    private record Strike(Bolt bolt, List<Spark> sparks) {
    }

    private final List<Strike> strikes = new ArrayList<>();

    public CritLightning() {
        super("CritLightning", "A branching lightning bolt with real light on every critical hit", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        strikes.clear();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!(event.entity instanceof LivingEntity target)) return;
        if (!always.isEnabled() && !CombatMemory.isCrit()) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vec3 end = target.getBoundingBox().getCenter().add(0, target.getBbHeight() * 0.2, 0);
        Vec3 start = end.add((random.nextDouble() - 0.5) * 2.5, height.get(), (random.nextDouble() - 0.5) * 2.5);
        List<Vec3[]> segments = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        bolt(segments, widths, start, end, 1f, branches.getInt(), random);
        List<Spark> sparks = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            Vec3 v = new Vec3(random.nextGaussian(), Math.abs(random.nextGaussian()) * 0.8 + 0.3, random.nextGaussian()).normalize().scale(2 + random.nextDouble() * 4);
            sparks.add(new Spark(end, v));
        }
        if (strikes.size() > 6) strikes.removeFirst();
        strikes.add(new Strike(new Bolt(segments, widths, end, System.currentTimeMillis(), random.nextLong()), sparks));
    }

    private static void bolt(List<Vec3[]> out, List<Float> widths, Vec3 from, Vec3 to, float width, int branches, ThreadLocalRandom random) {
        List<Vec3> points = new ArrayList<>(List.of(from, to));
        double offset = from.distanceTo(to) * 0.22;
        for (int level = 0; level < 5; level++) {
            List<Vec3> next = new ArrayList<>();
            for (int i = 0; i < points.size() - 1; i++) {
                Vec3 a = points.get(i);
                Vec3 b = points.get(i + 1);
                Vec3 along = b.subtract(a).normalize();
                Vec3 side = along.cross(new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian())).normalize();
                Vec3 mid = a.add(b).scale(0.5).add(side.scale((random.nextDouble() - 0.5) * 2 * offset));
                next.add(a);
                next.add(mid);
            }
            next.add(points.getLast());
            points = next;
            offset *= 0.5;
        }
        for (int i = 0; i < points.size() - 1; i++) {
            out.add(new Vec3[] { points.get(i), points.get(i + 1) });
            widths.add(width * (1 - i / (float) points.size() * 0.4f));
        }
        for (int b = 0; b < branches; b++) {
            int at = 4 + random.nextInt(Math.max(1, points.size() - 10));
            Vec3 origin = points.get(Math.min(at, points.size() - 1));
            Vec3 dir = new Vec3(random.nextGaussian(), -0.6 - random.nextDouble(), random.nextGaussian()).normalize();
            double length = from.distanceTo(to) * (0.2 + random.nextDouble() * 0.3);
            bolt(out, widths, origin, origin.add(dir.scale(length)), width * 0.45f, 0, random);
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        float life = duration.getFloat() * 1000;
        strikes.removeIf(s -> now - s.bolt.start > life + 400);
        if (strikes.isEmpty()) return;
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        int base = Color.withAlpha(color.getColor(), 255);
        for (Strike strike : strikes) {
            Bolt bolt = strike.bolt;
            float t = (now - bolt.start) / life;
            if (t < 1) {
                float flicker = (float) (0.55 + 0.45 * Math.abs(Math.sin((now - bolt.start) * 0.06 + bolt.seed % 7)));
                float fade = (1 - t) * (1 - t) * flicker;
                for (int i = 0; i < bolt.segments.size(); i++) {
                    Vec3[] seg = bolt.segments.get(i);
                    double w = bolt.widths.get(i) * thickness.get();
                    int outer = Color.multiplyAlpha(base, 0.35f * fade);
                    int core = Color.multiplyAlpha(0xFFFFFFFF, 0.95f * fade);
                    JapanFx.streak(glow, camera, seg[0], seg[1], 0.16 * w, outer, outer);
                    JapanFx.streak(glow, camera, seg[0], seg[1], 0.05 * w, Color.multiplyAlpha(base, 0.8f * fade), Color.multiplyAlpha(base, 0.8f * fade));
                    JapanFx.streak(glow, camera, seg[0], seg[1], 0.018 * w, core, core);
                }
                JapanFx.glow(glow, camera, bolt.ground, 0.9, Color.multiplyAlpha(base, 0.5f * fade));
                JapanFx.glow(glow, camera, bolt.ground, 0.3, Color.multiplyAlpha(0xFFFFFFFF, 0.8f * fade));
                if (light.isEnabled()) {
                    DynamicLights.add(bolt.ground, color.getColor(), 10, 1.6f * fade);
                    DynamicLights.add(bolt.segments.get(bolt.segments.size() / 3)[0], color.getColor(), 8, 0.9f * fade);
                }
            }
            float st = (now - bolt.start) / 1000f;
            float sparkFade = Math.max(0, 1 - st / ((life + 400) / 1000f));
            for (Spark spark : strike.sparks) {
                Vec3 p = spark.from.add(spark.velocity.scale(st)).add(0, -9.0 * st * st * 0.5, 0);
                Vec3 v = spark.velocity.add(0, -9.0 * st, 0).normalize().scale(0.18);
                int c = Color.multiplyAlpha(base, sparkFade);
                JapanFx.streak(glow, camera, p.subtract(v), p, 0.025, Color.multiplyAlpha(c, 0.1f), Color.multiplyAlpha(0xFFFFFFFF, sparkFade));
            }
        }
        glow.submit();
    }
}
