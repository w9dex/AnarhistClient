package dev.features.visuals.world;

import dev.features.visuals.esp.Glow;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.gfx.world.ColorFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Set;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Trails extends Module {
    private static final double MIN_STEP = 0.04;
    private static final int TUBE_SIDES = 12;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Ribbon: a band from the feet up. Tube: a round tube at the waist",
        "Ribbon", List.of("Ribbon", "Tube")));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow",
        "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting length = add(new NumberSetting("Length", "How long the trail stays, in seconds", 1.2, 0.3, 4, 0.1));
    private final NumberSetting height = add(new NumberSetting("Height", "How tall the ribbon is", 1.0, 0.2, 2, 0.05).visibleWhen(() -> mode.is("Ribbon")));
    private final NumberSetting thickness = add(new NumberSetting("Thickness", "How thick the tube is", 0.08, 0.02, 0.3, 0.01).visibleWhen(() -> mode.is("Tube")));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "", 0.6, 0.1, 1, 0.05));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "Light around the trail", true));
    private final BooleanSetting petals = add(new BooleanSetting("Petals", "Cherry blossom petals fall off the trail", true));
    private final BooleanSetting others = add(new BooleanSetting("Others", "Trails behind other players too", false));

    private record Point(Vec3 position, long time) {
    }

    private final Map<UUID, ArrayDeque<Point>> trails = new HashMap<>();
    private final long start = System.currentTimeMillis();
    private final dev.gfx.world.SakuraPetals sakura = new dev.gfx.world.SakuraPetals();
    private final Map<UUID, Double> petalTimers = new HashMap<>();
    private final Set<UUID> seen = new HashSet<>();

    public Trails() {
        super("Trails", "A glowing trail behind you", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        trails.clear();
        sakura.clear();
        petalTimers.clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        long keep = (long) (length.get() * 1000);
        float time = (now - start) / 1000f;

        seen.clear();
        for (AbstractClientPlayer player : mc.level.players()) {
            boolean self = player == mc.player;
            if (!self && !others.isEnabled()) continue;
            if (player.isSpectator()) continue;
            seen.add(player.getUUID());

            ArrayDeque<Point> points = trails.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
            Vec3 position = player.getPosition(event.partialTicks);
            Point last = points.peekLast();
            if (last != null && last.position.distanceToSqr(position) > 64) points.clear();
            if (last == null || last.position.distanceToSqr(position) > MIN_STEP * MIN_STEP) points.addLast(new Point(position, now));
            while (!points.isEmpty() && now - points.peekFirst().time > keep) points.removeFirst();

            if (petals.isEnabled() && last != null) {
                double moved = last.position.distanceTo(position);
                double timer = petalTimers.getOrDefault(player.getUUID(), 0.0) + moved * 2.5;
                while (timer >= 1) {
                    timer -= 1;
                    double lift = mode.is("Tube") ? 0.9 : height.get() * (0.3 + Math.random() * 0.7);
                    sakura.drop(position.add((Math.random() - 0.5) * 0.3, lift * player.getScale(), (Math.random() - 0.5) * 0.3), position.y);
                }
                petalTimers.put(player.getUUID(), timer);
            }

            boolean hideHead = self && mc.options.getCameraType().isFirstPerson();
            draw(event.world, points, position, now, keep, time, player.getScale(), hideHead);
        }
        trails.keySet().retainAll(seen);
        petalTimers.keySet().retainAll(seen);
        int tint = style.is("Sakura") ? 0 : ColorFx.color(style, color, color2, 0.5f, time);
        sakura.render(event.world, tint, style.is("Sakura") ? 0 : 0.45f);
    }

    private void draw(World3D world, ArrayDeque<Point> points, Vec3 current, long now, long keep, float time, float scale, boolean hideHead) {
        if (points.size() < 2) return;
        List<Vec3> path = new ArrayList<>(points.size() + 1);
        List<Float> fades = new ArrayList<>(points.size() + 1);
        for (Iterator<Point> iterator = points.iterator(); iterator.hasNext(); ) {
            Point point = iterator.next();
            path.add(point.position);
            fades.add(1 - (now - point.time) / (float) keep);
        }
        path.add(current);
        fades.add(1f);

        if (hideHead) {
            while (path.size() > 2 && path.get(path.size() - 1).distanceToSqr(path.get(path.size() - 2)) < 0.25 && fades.get(fades.size() - 2) > 0.85f) {
                path.remove(path.size() - 1);
                fades.remove(fades.size() - 1);
            }
        }

        if (mode.is("Tube")) drawTube(world, path, fades, time, scale);
        else drawRibbon(world, path, fades, time, scale);
    }

    private void drawRibbon(World3D world, List<Vec3> path, List<Float> fades, float time, float scale) {
        World3D.Mesh fill = world.mesh(World3D.Layer.GLOW).afterTerrain();
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW).afterTerrain();
        double top = height.get() * scale;
        float alpha = opacity.getFloat() * 0.7f;

        for (int i = 0; i < path.size() - 1; i++) {
            Vec3 a = path.get(i);
            Vec3 b = path.get(i + 1);
            float fadeA = ease(fades.get(i));
            float fadeB = ease(fades.get(i + 1));
            int colorA = ColorFx.color(style, color, color2, (float) i / path.size(), time);
            int colorB = ColorFx.color(style, color, color2, (float) (i + 1) / path.size(), time);

            Vec3 topA = a.add(0, top * (0.4 + 0.6 * fadeA), 0);
            Vec3 topB = b.add(0, top * (0.4 + 0.6 * fadeB), 0);
            fill.quad(a, ColorFx.withAlpha(colorA, alpha * fadeA * 0.25f), b, ColorFx.withAlpha(colorB, alpha * fadeB * 0.25f),
                topB, ColorFx.withAlpha(colorB, alpha * fadeB), topA, ColorFx.withAlpha(colorA, alpha * fadeA));

            if (glow.isEnabled()) {
                Vec3 edgeA = topA.add(0, 0.02 * scale, 0);
                Vec3 edgeB = topB.add(0, 0.02 * scale, 0);
                Vec3 haloA = topA.add(0, 0.18 * scale * fadeA, 0);
                Vec3 haloB = topB.add(0, 0.18 * scale * fadeB, 0);
                light.quad(topA.add(0, -0.02 * scale, 0), ColorFx.withAlpha(colorA, fadeA), topB.add(0, -0.02 * scale, 0), ColorFx.withAlpha(colorB, fadeB),
                    edgeB, ColorFx.withAlpha(colorB, fadeB), edgeA, ColorFx.withAlpha(colorA, fadeA));
                light.quad(edgeA, ColorFx.withAlpha(colorA, 0.4f * fadeA), edgeB, ColorFx.withAlpha(colorB, 0.4f * fadeB),
                    haloB, ColorFx.withAlpha(colorB, 0), haloA, ColorFx.withAlpha(colorA, 0));
            }
        }

        fill.submit();
        light.submit();
    }

    private void drawTube(World3D world, List<Vec3> path, List<Float> fades, float time, float scale) {
        World3D.Mesh fill = world.mesh(World3D.Layer.SURFACE).afterTerrain();
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW).afterTerrain();
        double lift = 0.9 * scale;
        float alpha = opacity.getFloat();
        double radius = thickness.get() * scale;

        Vec3[][] rings = new Vec3[path.size()][];
        Vec3[][] halos = new Vec3[path.size()][];
        Vec3 previousSide = null;
        for (int i = 0; i < path.size(); i++) {
            Vec3 center = path.get(i).add(0, lift, 0);
            Vec3 direction = path.get(Math.min(i + 1, path.size() - 1)).subtract(path.get(Math.max(i - 1, 0)));
            if (direction.lengthSqr() < 1.0e-8) direction = new Vec3(0, 0, 1);
            direction = direction.normalize();
            Vec3 side = previousSide == null ? direction.cross(new Vec3(0, 1, 0)) : previousSide.subtract(direction.scale(previousSide.dot(direction)));
            if (side.lengthSqr() < 1.0e-6) side = direction.cross(new Vec3(1, 0, 0));
            side = side.normalize();
            previousSide = side;
            Vec3 normal = side.cross(direction).normalize();

            float fade = ease(fades.get(i));
            double r = radius * (0.25 + 0.75 * fade);
            rings[i] = new Vec3[TUBE_SIDES + 1];
            halos[i] = new Vec3[TUBE_SIDES + 1];
            for (int s = 0; s <= TUBE_SIDES; s++) {
                double angle = Math.PI * 2 * s / TUBE_SIDES;
                Vec3 out = side.scale(Math.cos(angle)).add(normal.scale(Math.sin(angle)));
                rings[i][s] = center.add(out.scale(r));
                halos[i][s] = center.add(out.scale(r * 2.6));
            }
        }

        Vec3 lightDirection = new Vec3(0.3, 1, 0.4).normalize();
        for (int i = 0; i < path.size() - 1; i++) {
            float fadeA = ease(fades.get(i));
            float fadeB = ease(fades.get(i + 1));
            int colorA = ColorFx.color(style, color, color2, (float) i / path.size(), time);
            int colorB = ColorFx.color(style, color, color2, (float) (i + 1) / path.size(), time);
            Vec3 centerA = path.get(i).add(0, lift, 0);
            for (int s = 0; s < TUBE_SIDES; s++) {
                Vec3 out = rings[i][s].subtract(centerA).normalize();
                float shade = (float) (0.6 + 0.55 * Math.max(0, out.dot(lightDirection)));
                int a = ColorFx.withAlpha(ColorFx.shade(colorA, shade), alpha * fadeA);
                int b = ColorFx.withAlpha(ColorFx.shade(colorB, shade), alpha * fadeB);
                fill.quad(rings[i][s], a, rings[i + 1][s], b, rings[i + 1][s + 1], b, rings[i][s + 1], a);

                if (glow.isEnabled()) {
                    int glowA = ColorFx.withAlpha(colorA, 0.18f * fadeA);
                    int glowB = ColorFx.withAlpha(colorB, 0.18f * fadeB);
                    light.quad(halos[i][s], glowA, halos[i + 1][s], glowB, halos[i + 1][s + 1], glowB, halos[i][s + 1], glowA);
                }
            }
        }

        fill.submit();
        light.submit();
    }

    private static float ease(float fade) {
        float t = Math.clamp(fade, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
