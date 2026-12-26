package dev.features.visuals.self;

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
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class ElytraEffects extends Module {
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFEAF4FF));
    private final BooleanSetting contrails = add(new BooleanSetting("Contrails", "White trails from the wing tips", true));
    private final BooleanSetting wind = add(new BooleanSetting("Wind", "Streaks of air rushing past", true));
    private final BooleanSetting rings = add(new BooleanSetting("Air Rings", "Rings of pushed air at high speed", true));
    private final NumberSetting ringSpeed = add(new NumberSetting("Ring Speed", "Blocks per second for the rings", 28, 10, 60, 1).visibleWhen(rings::isEnabled));
    private final NumberSetting trailLength = add(new NumberSetting("Trail Length", "Seconds the contrails last", 1.2, 0.3, 3, 0.1).visibleWhen(contrails::isEnabled));

    private record Point(Vec3 position, long time) {
    }

    private record Streak(Vec3 from, Vec3 direction, double length, long start, float life) {
    }

    private record Ring(Vec3 center, Vec3 axis, long start) {
    }

    private final Deque<Point> leftTrail = new ArrayDeque<>();
    private final Deque<Point> rightTrail = new ArrayDeque<>();
    private final List<Streak> streaks = new ArrayList<>();
    private final List<Ring> airRings = new ArrayList<>();
    private long lastRing;
    private double pendingWind;
    private long lastNanos;

    public ElytraEffects() {
        super("ElytraEffects", "Contrails, wind and air rings while gliding", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        leftTrail.clear();
        rightTrail.clear();
        streaks.clear();
        airRings.clear();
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
        boolean flying = player.isFallFlying();
        Vec3 motion = player.getDeltaMovement();
        double speed = motion.length() * 20;
        Vec3 dir = motion.lengthSqr() > 1.0e-6 ? motion.normalize() : player.getLookAngle();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        if (flying) {
            float yaw = (float) Math.toRadians(Mth.rotLerp(event.partialTicks, player.yBodyRotO, player.yBodyRot));
            Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
            Vec3 body = player.getPosition(event.partialTicks).add(0, player.getBbHeight() * 0.5, 0).subtract(dir.scale(0.3));
            leftTrail.addFirst(new Point(body.subtract(right.scale(0.85)), now));
            rightTrail.addFirst(new Point(body.add(right.scale(0.85)), now));

            if (wind.isEnabled() && speed > 6) {
                pendingWind += delta * Math.min(80, speed * 2.2);
                while (pendingWind >= 1) {
                    pendingWind--;
                    Vec3 side = dir.cross(JapanFx.UP);
                    if (side.lengthSqr() < 1.0e-6) side = new Vec3(1, 0, 0);
                    side = side.normalize();
                    Vec3 upish = side.cross(dir).normalize();
                    double a = random.nextDouble() * Math.PI * 2;
                    double r = 0.8 + random.nextDouble() * 2.2;
                    Vec3 at = body.add(dir.scale(2 + random.nextDouble() * 6)).add(side.scale(Math.cos(a) * r)).add(upish.scale(Math.sin(a) * r));
                    streaks.add(new Streak(at, dir, 0.6 + speed * 0.04, now, 0.35f + random.nextFloat() * 0.25f));
                }
            }
            if (rings.isEnabled() && speed > ringSpeed.get() && now - lastRing > 450) {
                lastRing = now;
                airRings.add(new Ring(body.subtract(dir.scale(0.5)), dir, now));
            }
        }
        long life = (long) (trailLength.get() * 1000);
        while (!leftTrail.isEmpty() && now - leftTrail.peekLast().time > life) leftTrail.removeLast();
        while (!rightTrail.isEmpty() && now - rightTrail.peekLast().time > life) rightTrail.removeLast();

        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        int c = Color.withAlpha(color.getColor(), 255);
        if (contrails.isEnabled()) {
            drawTrail(light, camera, leftTrail, now, life, c);
            drawTrail(light, camera, rightTrail, now, life, c);
        }
        for (Iterator<Streak> iterator = streaks.iterator(); iterator.hasNext(); ) {
            Streak streak = iterator.next();
            float t = (now - streak.start) / 1000f / streak.life;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float alpha = (float) Math.sin(Math.PI * t) * 0.45f;
            Vec3 end = streak.from.add(streak.direction.scale(streak.length));
            JapanFx.streak(light, camera, streak.from, end, 0.02, Color.multiplyAlpha(c, 0), Color.multiplyAlpha(c, alpha));
        }
        for (Iterator<Ring> iterator = airRings.iterator(); iterator.hasNext(); ) {
            Ring ring = iterator.next();
            float t = (now - ring.start) / 600f;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            double radius = 0.5 + 2.2 * (1 - (1 - t) * (1 - t));
            Vec3 a = ring.axis.cross(JapanFx.UP);
            if (a.lengthSqr() < 1.0e-6) a = new Vec3(1, 0, 0);
            a = a.normalize();
            Vec3 b = a.cross(ring.axis).normalize();
            int col = Color.multiplyAlpha(c, 0.5f * (1 - t));
            int segments = 40;
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments;
                double a1 = Math.PI * 2 * (i + 1) / segments;
                Vec3 p0 = ring.center.add(a.scale(Math.cos(a0) * radius)).add(b.scale(Math.sin(a0) * radius));
                Vec3 p1 = ring.center.add(a.scale(Math.cos(a1) * radius)).add(b.scale(Math.sin(a1) * radius));
                JapanFx.streak(light, camera, p0, p1, 0.06 * (1 - t) + 0.01, col, col);
            }
        }
        light.submit();
    }

    private static void drawTrail(World3D.Mesh light, Vec3 camera, Deque<Point> trail, long now, long life, int color) {
        Point previous = null;
        for (Point point : trail) {
            if (previous != null) {
                float a0 = 1 - (float) (now - previous.time) / life;
                float a1 = 1 - (float) (now - point.time) / life;
                JapanFx.streak(light, camera, previous.position, point.position, 0.05 * a0 + 0.01,
                    Color.multiplyAlpha(color, 0.6f * a0 * a0), Color.multiplyAlpha(color, 0.6f * a1 * a1));
            }
            previous = point;
        }
    }
}
