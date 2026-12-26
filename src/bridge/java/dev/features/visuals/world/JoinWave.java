package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public class JoinWave extends Module {
    private static final double LIFT = 0.03;
    private static final double[][] SMOOTH = { { 0, 0 }, { 0.3, 0 }, { -0.3, 0 }, { 0, 0.3 }, { 0, -0.3 } };

    private final NumberSetting size = add(new NumberSetting("Size", "How far the rings fly out", 4.5, 1.5, 10, 0.1));
    private final NumberSetting duration = add(new NumberSetting("Duration", "How long the whole effect lasts, in seconds", 2.4, 0.8, 5, 0.1));
    private final NumberSetting dashes = add(new NumberSetting("Dashes", "How many dashes make up the main ring", 24, 8, 64, 1));
    private final NumberSetting glow = add(new NumberSetting("Glow", "How strong the light around everything is", 1.6, 0, 3, 0.05));
    private final NumberSetting saturation = add(new NumberSetting("Saturation", "How rich the theme colors get", 0.85, 0, 1, 0.05));
    private final BooleanSetting respawn = add(new BooleanSetting("On Respawn", "Also plays after a respawn or a dimension change", true));
    private final BooleanSetting beam = add(new BooleanSetting("Beam", "A pillar of light shoots up from the player", true));
    private final BooleanSetting scan = add(new BooleanSetting("Scan Ring", "A dashed ring rises up around the player", true));
    private final BooleanSetting sparks = add(new BooleanSetting("Sparks", "Sparks spiral up and scatter", true));
    private final NumberSetting sparkCount = add(new NumberSetting("Spark Count", "", 36, 8, 96, 1).visibleWhen(sparks::isEnabled));

    private record Wave(Vec3 center, long start, double spin, Map<Long, Double> ground) {
    }

    private static final class Spark {
        Vec3 pos;
        Vec3 vel;
        final float life;
        final float hue;
        float age;

        Spark(Vec3 pos, Vec3 vel, float life, float hue) {
            this.pos = pos;
            this.vel = vel;
            this.life = life;
            this.hue = hue;
        }
    }

    private final class Ground {
        final World3D.Mesh mesh;
        Wave wave;

        Ground(World3D.Mesh mesh) {
            this.mesh = mesh;
        }

        Vec3 map(Vec3 p) {
            double base = wave.center.y;
            double top = smoothGround(wave, p.x, p.z);
            double y = Double.isNaN(top) ? base : top;
            return new Vec3(p.x, y + (p.y - base), p.z);
        }

        void quad(Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc, Vec3 d, int cd) {
            mesh.quad(map(a), ca, map(b), cb, map(c), cc, map(d), cd);
        }

        void triangle(Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc) {
            mesh.triangle(map(a), ca, map(b), cb, map(c), cc);
        }
    }

    private final List<Wave> waves = new ArrayList<>();
    private final List<Spark> particles = new ArrayList<>();
    private int pendingTicks = -1;
    private long lastFrame;

    public JoinWave() {
        super("JoinWave", "A dashed ring flies out from you when you enter a world", Category.RENDER);
    }

    @Override
    protected void onEnable() {
        if (Minecraft.getInstance().player != null) pendingTicks = 0;
    }

    @Override
    protected void onDisable() {
        waves.clear();
        particles.clear();
        pendingTicks = -1;
    }

    @EventHandler
    private void onJoin(GameJoinedEvent event) {
        pendingTicks = 12;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        waves.clear();
        particles.clear();
        if (respawn.isEnabled()) pendingTicks = 12;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (pendingTicks < 0 || mc.player == null || mc.level == null) return;
        if (pendingTicks-- > 0) return;
        pendingTicks = -1;
        spawn(mc.player.position());
    }

    private void spawn(Vec3 feet) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        waves.add(new Wave(feet, System.currentTimeMillis(), random.nextDouble(Math.PI * 2), new HashMap<>()));
        if (waves.size() > 4) waves.removeFirst();
        if (!sparks.isEnabled()) return;
        int count = sparkCount.getInt();
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2 * i / count + random.nextDouble(-0.15, 0.15);
            double out = random.nextDouble(1.2, 3.2);
            double up = random.nextDouble(2.5, 6.5);
            double swirl = random.nextDouble(0.8, 1.8);
            Vec3 dir = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            Vec3 tangent = new Vec3(-dir.z, 0, dir.x);
            Vec3 vel = dir.scale(out).add(tangent.scale(swirl)).add(0, up, 0);
            Vec3 pos = feet.add(dir.scale(random.nextDouble(0.1, 0.5))).add(0, random.nextDouble(0.05, 1.6), 0);
            particles.add(new Spark(pos, vel, (float) random.nextDouble(1.2, 2.2), (float) i / count));
        }
    }

    private double smoothGround(Wave wave, double x, double z) {
        double sum = 0;
        int count = 0;
        for (double[] o : SMOOTH) {
            double h = ground(wave, x + o[0], z + o[1]);
            if (!Double.isNaN(h)) {
                sum += h;
                count++;
            }
        }
        return count == 0 ? Double.NaN : sum / count;
    }

    private double ground(Wave wave, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        long key = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
        Double cached = wave.ground.get(key);
        if (cached != null) return cached;
        Minecraft mc = Minecraft.getInstance();
        double result = Double.NaN;
        if (mc.level != null) {
            double base = wave.center.y;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int y = (int) Math.floor(base + 2.0); y >= (int) Math.floor(base - 4.0); y--) {
                pos.set(bx, y, bz);
                VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
                if (shape.isEmpty()) continue;
                double top = y + shape.max(Direction.Axis.Y);
                if (top <= base + 2.05) result = top;
                break;
            }
        }
        wave.ground.put(key, result);
        return result;
    }

    private int vivid(int color) {
        float[] hsv = Color.toHsv(color);
        float s = hsv[1] < 0.04f ? hsv[1] : Math.min(1, Math.max(hsv[1], saturation.getFloat()) * 1.1f);
        return Color.withAlpha(Color.hsv(hsv[0], s, 1), Color.alpha(color));
    }

    private int accent(float position) {
        return vivid(Theme.accentAt(position));
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        float dt = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1000f, 0.05f);
        lastFrame = now;
        long life = (long) (duration.get() * 1000);
        waves.removeIf(wave -> now - wave.start > life);
        if (waves.isEmpty() && particles.isEmpty()) return;

        Vec3 camera = event.world.camera();
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Ground ground = new Ground(light);
        for (Wave wave : waves) {
            ground.wave = wave;
            drawWave(ground, light, camera, wave, (now - wave.start) / (float) life, (now - wave.start) / 1000f);
        }
        updateSparks(light, camera, dt);
        light.submit();
    }

    private void drawWave(Ground ground, World3D.Mesh mesh, Vec3 camera, Wave wave, float t, float seconds) {
        Vec3 center = wave.center.add(0, LIFT, 0);
        double max = size.get();
        float g = glow.getFloat();
        float fade = t < 0.08f ? t / 0.08f : (float) Math.pow(1 - (t - 0.08f) / 0.92f, 1.3);

        float open = easeOutExpo(Math.min(1, t * 1.25f));
        double radius = max * (0.2 + 0.8 * open);
        double band = 0.15 * (1 - 0.45 * t) * Math.max(1, max / 4);
        double rotation = wave.spin + seconds * 1.4 + open * 1.2;
        int count = dashes.getInt();
        if (g > 0) {
            softRing(ground, center, radius, band * 9, accent(0), fade * 0.22f * g);
            dashedRing(ground, center.add(0, 0.001, 0), radius, band * 4.5, count, 0.66, rotation, fade * 0.3f * g, 0, 0);
        }
        dashedRing(ground, center.add(0, 0.003, 0), radius, band, count, 0.62, rotation, fade, 0, 0.55f);

        float t2 = Math.max(0, t - 0.1f) / 0.9f;
        if (t2 > 0) {
            double radius2 = max * (0.12 + 0.62 * easeOutExpo(Math.min(1, t2 * 1.3f)));
            double rotation2 = -wave.spin - seconds * 2.2;
            if (g > 0) dashedRing(ground, center.add(0, 0.004, 0), radius2, band * 2.4, count * 2, 0.45, rotation2, fade * 0.3f * g, 0.5f, 0);
            dashedRing(ground, center.add(0, 0.005, 0), radius2, band * 0.6, count * 2, 0.4, rotation2, fade, 0.5f, 0.45f);
        }

        float t3 = Math.min(1, t * 2.2f);
        if (t3 < 1) {
            double shock = max * 1.25 * easeOutExpo(t3);
            float a = (1 - t3) * (1 - t3);
            int c = accent(0.25f);
            if (g > 0) softRing(ground, center.add(0, 0.006, 0), shock, 0.9 * (1 - t3) + 0.2, c, a * 0.35f * g);
            softRing(ground, center.add(0, 0.007, 0), shock, 0.08 + 0.16 * (1 - t3), Color.lerp(c, Color.WHITE, 0.3f), a);
        }

        if (t < 0.45f) {
            float flash = 1 - t / 0.45f;
            int c = accent(0);
            softDisc(ground, center.add(0, 0.002, 0), max * 0.55 * (0.6 + 0.4 * (1 - flash)),
                Color.withAlpha(Color.lerp(c, Color.WHITE, 0.4f), Math.min(1, 0.6f * flash * (0.6f + 0.4f * g))), Color.withAlpha(c, 0));
        }

        tickMarks(ground, center, radius, max, t, fade, wave.spin + seconds * 0.5);

        if (beam.isEnabled()) drawBeam(mesh, camera, wave.center, t, g);
        if (scan.isEnabled()) drawScan(mesh, camera, wave.center, t, seconds, wave.spin, g);
    }

    private void softRing(Ground mesh, Vec3 center, double radius, double width, int color, float alpha) {
        if (alpha <= 0.003f) return;
        int c = Color.withAlpha(color, Math.min(1, alpha));
        int clear = Color.withAlpha(color, 0);
        int segments = Math.max(64, (int) (radius * 22));
        double in = Math.max(0, radius - width / 2), out = radius + width / 2;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            mesh.quad(center.add(d0.scale(in)), clear, center.add(d1.scale(in)), clear, center.add(d1.scale(radius)), c, center.add(d0.scale(radius)), c);
            mesh.quad(center.add(d0.scale(radius)), c, center.add(d1.scale(radius)), c, center.add(d1.scale(out)), clear, center.add(d0.scale(out)), clear);
        }
    }

    private void softDisc(Ground mesh, Vec3 center, double radius, int inner, int outer) {
        int rings = 6;
        int segments = 48;
        for (int r = 0; r < rings; r++) {
            double r0 = radius * r / rings, r1 = radius * (r + 1) / rings;
            int c0 = Color.lerp(inner, outer, (float) Math.pow(r / (float) rings, 0.7));
            int c1 = Color.lerp(inner, outer, (float) Math.pow((r + 1) / (float) rings, 0.7));
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
                mesh.quad(center.add(Math.cos(a0) * r0, 0, Math.sin(a0) * r0), c0, center.add(Math.cos(a1) * r0, 0, Math.sin(a1) * r0), c0,
                    center.add(Math.cos(a1) * r1, 0, Math.sin(a1) * r1), c1, center.add(Math.cos(a0) * r1, 0, Math.sin(a0) * r1), c1);
            }
        }
    }

    private void dashedRing(Ground mesh, Vec3 center, double radius, double width, int count, double fill, double rotation, float alpha, float colorShift, float whiten) {
        if (alpha <= 0.003f) return;
        double in = Math.max(0, radius - width / 2);
        double out = radius + width / 2;
        double slot = Math.PI * 2 / count;
        double length = slot * fill;
        int steps = Math.max(3, (int) Math.ceil(radius * length / 0.2));
        for (int i = 0; i < count; i++) {
            double a0 = rotation + slot * i;
            for (int s = 0; s < steps; s++) {
                float f0 = (float) s / steps, f1 = (float) (s + 1) / steps;
                double b0 = a0 + length * f0, b1 = a0 + length * f1;
                int c0 = dashColor(i, count, colorShift, f0, alpha, whiten);
                int c1 = dashColor(i, count, colorShift, f1, alpha, whiten);
                int e0 = Color.withAlpha(c0, 0), e1 = Color.withAlpha(c1, 0);
                Vec3 d0 = new Vec3(Math.cos(b0), 0, Math.sin(b0));
                Vec3 d1 = new Vec3(Math.cos(b1), 0, Math.sin(b1));
                mesh.quad(center.add(d0.scale(in)), e0, center.add(d1.scale(in)), e1, center.add(d1.scale(radius)), c1, center.add(d0.scale(radius)), c0);
                mesh.quad(center.add(d0.scale(radius)), c0, center.add(d1.scale(radius)), c1, center.add(d1.scale(out)), e1, center.add(d0.scale(out)), e0);
            }
        }
    }

    private int dashColor(int index, int count, float shift, float along, float alpha, float whiten) {
        int base = accent((float) index / count + shift + along / count);
        float taper = (float) Math.sin(Math.PI * Math.clamp(along, 0.02f, 0.98f));
        int bright = Color.lerp(base, Color.WHITE, whiten * taper);
        return Color.withAlpha(bright, Math.min(1, alpha * (0.45f + 0.55f * taper)));
    }

    private void tickMarks(Ground mesh, Vec3 center, double radius, double max, float t, float fade, double rotation) {
        int marks = 8;
        double inner = radius + max * 0.06;
        double outer = inner + max * 0.1 * (1 - t * 0.5);
        int parts = 4;
        for (int i = 0; i < marks; i++) {
            double a = rotation + Math.PI * 2 * i / marks;
            Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
            Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(0.035);
            int c = Color.lerp(accent((float) i / marks), Color.WHITE, 0.35f);
            for (int p = 0; p < parts; p++) {
                float f0 = (float) p / parts, f1 = (float) (p + 1) / parts;
                int c0 = Color.withAlpha(c, fade * (1 - f0)), c1 = Color.withAlpha(c, fade * (1 - f1));
                Vec3 p0 = center.add(dir.scale(inner + (outer - inner) * f0)).add(0, 0.008, 0);
                Vec3 p1 = center.add(dir.scale(inner + (outer - inner) * f1)).add(0, 0.008, 0);
                mesh.quad(p0.subtract(side), c0, p0.add(side), c0, p1.add(side), c1, p1.subtract(side), c1);
                mesh.quad(p0.subtract(side.scale(4)), Color.withAlpha(c0, 0), p0.subtract(side), Color.multiplyAlpha(c0, 0.35f * glow.getFloat()),
                    p1.subtract(side), Color.multiplyAlpha(c1, 0.35f * glow.getFloat()), p1.subtract(side.scale(4)), Color.withAlpha(c1, 0));
                mesh.quad(p0.add(side), Color.multiplyAlpha(c0, 0.35f * glow.getFloat()), p0.add(side.scale(4)), Color.withAlpha(c0, 0),
                    p1.add(side.scale(4)), Color.withAlpha(c1, 0), p1.add(side), Color.multiplyAlpha(c1, 0.35f * glow.getFloat()));
            }
        }
    }

    private void drawBeam(World3D.Mesh mesh, Vec3 camera, Vec3 feet, float t, float g) {
        float rise = easeOutExpo(Math.min(1, t * 2.5f));
        float alpha = t < 0.05f ? t / 0.05f : (float) Math.pow(Math.max(0, 1 - (t - 0.05f) / 0.65f), 1.6);
        if (alpha <= 0.003f) return;
        double height = 2 + 16 * rise;
        int c = accent(0.1f);
        double width = 0.6 * (1 - t * 0.55);
        Vec3 base = feet.add(0, LIFT, 0);
        if (g > 0) {
            JapanFx.beam(mesh, base, height * 0.7, width * 2.6, Color.withAlpha(c, Math.min(1, 0.16f * alpha * g)), 24);
            JapanFx.beam(mesh, base, height * 0.9, width * 1.5, Color.withAlpha(c, Math.min(1, 0.3f * alpha * g)), 24);
        }
        JapanFx.beam(mesh, base, height, width, Color.withAlpha(c, 0.55f * alpha), 20);
        JapanFx.beam(mesh, base, height * 0.85, width * 0.35, Color.withAlpha(Color.lerp(c, Color.WHITE, 0.65f), 0.9f * alpha), 12);
        if (g > 0) {
            JapanFx.glow(mesh, camera, feet.add(0, 0.9, 0), 2.6 * (0.5 + 0.5 * alpha), Color.withAlpha(c, Math.min(1, 0.35f * alpha * g)));
            JapanFx.glow(mesh, camera, feet.add(0, 0.9, 0), 1.0 * (0.5 + 0.5 * alpha), Color.withAlpha(Color.lerp(c, Color.WHITE, 0.5f), Math.min(1, 0.45f * alpha * g)));
        }
    }

    private void drawScan(World3D.Mesh mesh, Vec3 camera, Vec3 feet, float t, float seconds, double spin, float g) {
        for (int k = 0; k < 3; k++) {
            float local = (t - k * 0.09f) / 0.6f;
            if (local <= 0 || local >= 1) continue;
            float e = easeInOut(local);
            float alpha = (float) Math.sin(Math.PI * local) * (1 - k * 0.2f);
            double y = 0.05 + 2.1 * e;
            double radius = 0.75 + 0.25 * Math.sin(Math.PI * local) - k * 0.08;
            double rotation = spin + seconds * (k % 2 == 0 ? 3.0 : -3.0);
            Vec3 at = feet.add(0, y, 0);
            if (g > 0) floatingRing(mesh, at, radius, 0.3, 18, 0.6, rotation, alpha * 0.3f * g, k * 0.33f, 0);
            floatingRing(mesh, at, radius, 0.07, 18, 0.55, rotation, alpha, k * 0.33f, 0.5f);
        }
    }

    private void floatingRing(World3D.Mesh mesh, Vec3 center, double radius, double width, int count, double fill, double rotation, float alpha, float colorShift, float whiten) {
        if (alpha <= 0.003f) return;
        double in = radius - width / 2, out = radius + width / 2;
        double slot = Math.PI * 2 / count;
        int steps = 3;
        for (int i = 0; i < count; i++) {
            double a0 = rotation + slot * i;
            for (int s = 0; s < steps; s++) {
                float f0 = (float) s / steps, f1 = (float) (s + 1) / steps;
                double b0 = a0 + slot * fill * f0, b1 = a0 + slot * fill * f1;
                int c0 = dashColor(i, count, colorShift, f0, alpha, whiten), c1 = dashColor(i, count, colorShift, f1, alpha, whiten);
                int e0 = Color.withAlpha(c0, 0), e1 = Color.withAlpha(c1, 0);
                Vec3 d0 = new Vec3(Math.cos(b0), 0, Math.sin(b0)), d1 = new Vec3(Math.cos(b1), 0, Math.sin(b1));
                mesh.quad(center.add(d0.scale(in)), e0, center.add(d1.scale(in)), e1, center.add(d1.scale(radius)), c1, center.add(d0.scale(radius)), c0);
                mesh.quad(center.add(d0.scale(radius)), c0, center.add(d1.scale(radius)), c1, center.add(d1.scale(out)), e1, center.add(d0.scale(out)), e0);
            }
        }
    }

    private void updateSparks(World3D.Mesh mesh, Vec3 camera, float dt) {
        particles.removeIf(spark -> spark.age >= spark.life);
        Minecraft mc = Minecraft.getInstance();
        BlockPos.MutableBlockPos block = new BlockPos.MutableBlockPos();
        float g = glow.getFloat();
        for (Spark spark : particles) {
            spark.age += dt;
            Vec3 tangent = new Vec3(-spark.vel.z, 0, spark.vel.x).scale(1.6 * dt);
            spark.vel = spark.vel.add(tangent).scale(Math.pow(0.35, dt)).add(0, -4.5 * dt, 0);
            Vec3 next = spark.pos.add(spark.vel.scale(dt));
            if (mc.level != null) {
                block.set(Math.floor(next.x), Math.floor(next.y), Math.floor(next.z));
                VoxelShape shape = mc.level.getBlockState(block).getCollisionShape(mc.level, block);
                if (!shape.isEmpty()) {
                    double top = block.getY() + shape.max(Direction.Axis.Y);
                    if (next.y < top && spark.pos.y >= top - 0.05) {
                        next = new Vec3(next.x, top + 0.02, next.z);
                        spark.vel = new Vec3(spark.vel.x * 0.55, Math.abs(spark.vel.y) * 0.35, spark.vel.z * 0.55);
                    } else if (next.y < top) {
                        next = spark.pos;
                        spark.vel = new Vec3(-spark.vel.x * 0.4, spark.vel.y, -spark.vel.z * 0.4);
                    }
                }
            }
            spark.pos = next;
            float f = spark.age / spark.life;
            float alpha = f < 0.08f ? f / 0.08f : (float) Math.pow(1 - (f - 0.08f) / 0.92f, 1.3);
            int c = accent(spark.hue);
            int core = Color.lerp(c, Color.WHITE, 0.45f);
            Vec3 tail = spark.pos.subtract(spark.vel.scale(0.1));
            JapanFx.streak(mesh, camera, tail, spark.pos, 0.08, Color.withAlpha(c, 0), Color.withAlpha(core, alpha));
            if (g > 0) {
                JapanFx.glow(mesh, camera, spark.pos, 0.45, Color.withAlpha(c, Math.min(1, 0.35f * alpha * g)));
                JapanFx.glow(mesh, camera, spark.pos, 0.16, Color.withAlpha(core, Math.min(1, 0.7f * alpha * g)));
            }
        }
    }

    private static float easeOutExpo(float t) {
        return t >= 1 ? 1 : 1 - (float) Math.pow(2, -10 * t);
    }

    private static float easeInOut(float t) {
        t = Math.clamp(t, 0, 1);
        return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
    }
}
