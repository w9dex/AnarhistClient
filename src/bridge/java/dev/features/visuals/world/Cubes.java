package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Small glowing 3D cubes float up and tumble around you. */
public class Cubes extends Module {
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Sakura", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFF8FD3FF).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFB58CFF).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting amount = add(new NumberSetting("Amount", "Cubes per second", 6, 1, 30, 1));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far around you they appear", 3, 1, 8, 0.25));
    private final NumberSetting size = add(new NumberSetting("Size", "", 1, 0.4, 3, 0.05));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "", 0.55, 0.1, 1, 0.05));
    private final BooleanSetting edges = add(new BooleanSetting("Edges", "Glowing edges on each cube", true));
    private final BooleanSetting walking = add(new BooleanSetting("Only Moving", "Only spawn while you move", false));

    private record Cube(Vec3 at, Vec3 drift, Vec3 axis, long start, float life, float size, float spin, float hue) {
    }

    private final List<Cube> cubes = new ArrayList<>();
    private final long start = System.currentTimeMillis();
    private long lastNanos;
    private double pending;

    public Cubes() {
        super("Cubes", "Small glowing cubes float up and tumble around you", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        cubes.clear();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        long nanos = System.nanoTime();
        double delta = lastNanos == 0 ? 0 : Math.min((nanos - lastNanos) / 1.0e9, 0.05);
        lastNanos = nanos;
        long now = System.currentTimeMillis();
        float time = (now - start) / 1000f;

        boolean moving = player.getDeltaMovement().horizontalDistanceSqr() > 1.0e-4;
        if (!walking.isEnabled() || moving) pending += delta * amount.get();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vec3 feet = player.getPosition(event.partialTicks);
        while (pending >= 1) {
            pending--;
            double a = random.nextDouble() * Math.PI * 2;
            double r = 0.6 + random.nextDouble() * radius.get();
            Vec3 at = feet.add(Math.cos(a) * r, random.nextDouble() * 1.6, Math.sin(a) * r);
            Vec3 drift = new Vec3(random.nextGaussian() * 0.06, 0.18 + random.nextDouble() * 0.25, random.nextGaussian() * 0.06);
            Vec3 axis = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
            cubes.add(new Cube(at, drift, axis, now, 2.2f + random.nextFloat() * 1.8f, 0.05f + random.nextFloat() * 0.06f,
                1.2f + random.nextFloat() * 2.2f, random.nextFloat()));
        }
        if (cubes.size() > 300) cubes.subList(0, cubes.size() - 300).clear();

        World3D.Mesh surface = event.world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        for (Iterator<Cube> iterator = cubes.iterator(); iterator.hasNext(); ) {
            Cube cube = iterator.next();
            float t = (now - cube.start) / 1000f / cube.life;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float fade = Math.min(1, t * 5) * Math.min(1, (1 - t) * 3);
            double s = cube.size * size.get() * (0.6 + 0.4 * fade);
            Vec3 at = cube.at.add(cube.drift.scale(t * cube.life));
            double turn = time * cube.spin;
            Vec3[] box = axes(cube.axis, turn, s);
            int c = ColorFx.color(style, color, color2, cube.hue, time);
            JapanFx.box(surface, at, box[0], box[1], box[2], ColorFx.withAlpha(c, opacity.getFloat() * fade));
            if (edges.isEnabled()) edges(light, camera, at, box, ColorFx.withAlpha(Color.lerp(c, 0xFFFFFFFF, 0.35f), 0.85f * fade), s * 0.28);
            JapanFx.glow(light, camera, at, s * 4, ColorFx.withAlpha(c, 0.18f * fade));
        }
        surface.submit();
        light.submit();
    }

    /** Three half-edge vectors of a cube turned by an angle around an axis. */
    private static Vec3[] axes(Vec3 axis, double angle, double half) {
        Vec3[] base = { new Vec3(half, 0, 0), new Vec3(0, half, 0), new Vec3(0, 0, half) };
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        for (int i = 0; i < 3; i++) {
            Vec3 v = base[i];
            // Rodrigues' rotation
            base[i] = v.scale(cos).add(axis.cross(v).scale(sin)).add(axis.scale(axis.dot(v) * (1 - cos)));
        }
        return base;
    }

    private static void edges(World3D.Mesh light, Vec3 camera, Vec3 at, Vec3[] box, int color, double width) {
        for (int axis = 0; axis < 3; axis++) {
            Vec3 along = box[axis];
            Vec3 u = box[(axis + 1) % 3];
            Vec3 v = box[(axis + 2) % 3];
            for (int k = 0; k < 4; k++) {
                Vec3 offset = u.scale((k & 1) == 0 ? -1 : 1).add(v.scale((k & 2) == 0 ? -1 : 1));
                JapanFx.streak(light, camera, at.add(offset).subtract(along), at.add(offset).add(along), width, color, color);
            }
        }
    }
}
