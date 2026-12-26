package dev.gfx.world;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class Sparks {
    private static final int MAX = 800;

    private final List<Spark> sparks = new ArrayList<>();
    private long lastFrame;

    private static final class Spark {
        double x, y, z;
        double vx, vy, vz;
        float age;
        float life;
        float width;
        int color;
    }

    public void burst(Vec3 at, int count, double speed, int color) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count && sparks.size() < MAX; i++) {
            double u = random.nextDouble() * 2 - 1;
            double angle = random.nextDouble(Math.PI * 2);
            double r = Math.sqrt(1 - u * u);
            double v = speed * (0.4 + random.nextDouble() * 0.8);
            Spark spark = new Spark();
            spark.x = at.x;
            spark.y = at.y;
            spark.z = at.z;
            spark.vx = Math.cos(angle) * r * v;
            spark.vy = u * v + speed * 0.3;
            spark.vz = Math.sin(angle) * r * v;
            spark.life = 0.35f + random.nextFloat() * 0.45f;
            spark.width = 0.025f + random.nextFloat() * 0.025f;
            spark.color = random.nextFloat() < 0.3f ? 0xFFFFFFFF : color;
            sparks.add(spark);
        }
    }

    public void clear() {
        sparks.clear();
    }

    public void render(World3D world) {
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        if (sparks.isEmpty()) return;

        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        Vec3 camera = world.camera();
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.age += delta;
            if (s.age >= s.life) {
                sparks.remove(i);
                continue;
            }
            double drag = Math.exp(-3.5 * delta);
            s.vx *= drag;
            s.vz *= drag;
            s.vy = s.vy * drag - 9 * delta;
            s.x += s.vx * delta;
            s.y += s.vy * delta;
            s.z += s.vz * delta;

            float t = s.age / s.life;
            int color = Color.lerp(0xFFFFFFFF, s.color, Math.min(1, t * 2));
            float alpha = 1 - t * t;
            Vec3 head = new Vec3(s.x, s.y, s.z);
            Vec3 tail = head.subtract(s.vx * 0.045, s.vy * 0.045, s.vz * 0.045);
            JapanFx.streak(light, camera, tail, head, s.width, Color.withAlpha(color, 0), Color.withAlpha(color, alpha));
        }
        light.submit();
    }
}
