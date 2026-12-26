package dev.gfx.world;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class InkDrops {
    public static final int INK = 0xFF120A0A;

    private static final class Drop {
        Vec3 position;
        Vec3 velocity;
        final double size;
        final long start;
        final float life;
        final int color;

        Drop(Vec3 position, Vec3 velocity, double size, float life, int color) {
            this.position = position;
            this.velocity = velocity;
            this.size = size;
            this.start = System.currentTimeMillis();
            this.life = life;
            this.color = color;
        }
    }

    private record Splat(Vec3 center, double size, long start, float life, int color, long seed) {
    }

    private final List<Drop> drops = new ArrayList<>();
    private final List<Splat> splats = new ArrayList<>();
    private long lastNanos;

    public void burst(Vec3 at, Vec3 direction, int count, double speed, boolean both, int color) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            Vec3 jitter = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(0.35);
            Vec3 dir = direction.add(jitter).normalize();
            if (both && random.nextBoolean()) dir = dir.scale(-1);
            Vec3 velocity = dir.scale(speed * (0.4 + random.nextDouble() * 0.8)).add(0, speed * 0.25, 0);
            double size = 0.02 + random.nextDouble() * random.nextDouble() * 0.07;
            drops.add(new Drop(at, velocity, size, 0.6f + random.nextFloat() * 0.6f, color));
        }
    }

    public void splat(Vec3 center, double size, float life, int color) {
        splats.add(new Splat(center, size, System.currentTimeMillis(), life, color, ThreadLocalRandom.current().nextLong()));
    }

    public void clear() {
        drops.clear();
        splats.clear();
    }

    public void render(World3D world) {
        long nanos = System.nanoTime();
        double delta = lastNanos == 0 ? 0 : Math.min((nanos - lastNanos) / 1.0e9, 0.1);
        lastNanos = nanos;
        long now = System.currentTimeMillis();
        Vec3 camera = world.camera();
        World3D.Mesh ink = world.mesh(World3D.Layer.FILL);

        for (Iterator<Splat> iterator = splats.iterator(); iterator.hasNext(); ) {
            Splat splat = iterator.next();
            float t = (now - splat.start) / 1000f / splat.life;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            float grow = 1 - (1 - Math.min(1, t * 5)) * (1 - Math.min(1, t * 5));
            float alpha = t < 0.6f ? 0.85f : 0.85f * (1 - (t - 0.6f) / 0.4f);
            blob(ink, camera, splat.center, splat.size * grow, Color.withAlpha(splat.color, alpha), splat.seed);
        }

        for (Iterator<Drop> iterator = drops.iterator(); iterator.hasNext(); ) {
            Drop drop = iterator.next();
            float t = (now - drop.start) / 1000f / drop.life;
            if (t >= 1) {
                iterator.remove();
                continue;
            }
            drop.velocity = drop.velocity.scale(Math.pow(0.35, delta)).add(0, -9 * delta, 0);
            drop.position = drop.position.add(drop.velocity.scale(delta));
            float alpha = t < 0.7f ? 0.9f : 0.9f * (1 - (t - 0.7f) / 0.3f);
            int color = Color.withAlpha(drop.color, alpha);
            Vec3 tail = drop.position.subtract(drop.velocity.scale(0.025));
            JapanFx.streak(ink, camera, tail, drop.position, drop.size * 1.6, color, color);
            JapanFx.disc(ink, drop.position, JapanFx.billboard(camera, drop.position)[0], JapanFx.billboard(camera, drop.position)[1], drop.size, color, color, 8);
        }
        ink.submit();
    }

    private static void blob(World3D.Mesh mesh, Vec3 camera, Vec3 center, double size, int color, long seed) {
        Vec3[] axes = JapanFx.billboard(camera, center);
        java.util.Random random = new java.util.Random(seed);
        int points = 18;
        Vec3[] edge = new Vec3[points];
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            double r = size * (0.75 + random.nextDouble() * 0.45);
            edge[i] = center.add(axes[0].scale(Math.cos(a) * r)).add(axes[1].scale(Math.sin(a) * r));
        }
        for (int i = 0; i < points; i++) mesh.triangle(center, color, edge[i], color, edge[(i + 1) % points], color);
        for (int i = 0; i < 7; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            double d = size * (1.15 + random.nextDouble() * 0.8);
            double r = size * (0.05 + random.nextDouble() * 0.12);
            Vec3 at = center.add(axes[0].scale(Math.cos(a) * d)).add(axes[1].scale(Math.sin(a) * d));
            JapanFx.disc(mesh, at, axes[0], axes[1], r, color, color, 8);
        }
    }
}
