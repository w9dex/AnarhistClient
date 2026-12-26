package dev.gfx.world;

import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class SakuraPetals {
    public enum Shape { PETAL, MAPLE, POLLEN }

    private final int capacity;
    private static final double NEAR_HIDE = 0.35;
    private static final double NEAR_FADE = 1.0;
    private static final int[] PINKS = { 0xFFFFC1D6, 0xFFFFB0CB, 0xFFFFD6E4, 0xFFFF9EC2, 0xFFFFE4EE };

    private final List<Petal> petals = new ArrayList<>();
    private long lastFrame;

    public SakuraPetals() {
        this(600);
    }

    public SakuraPetals(int capacity) {
        this.capacity = capacity;
    }

    private static final class Petal {
        Vec3 breeze = Vec3.ZERO;
        float lift;
        double x, y, z;
        double vx, vy, vz;
        float size;
        float yaw, tilt, roll;
        float spinYaw, spinTilt, spinRoll;
        float sway;
        float age;
        float life;
        int color;
        double groundY;
        BlockPos support;
    }

    public void burst(Vec3 at, int count, double speed, double groundY) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count && petals.size() < capacity; i++) {
            double angle = random.nextDouble(Math.PI * 2);
            double out = speed * (0.4 + random.nextDouble() * 0.8);
            spawn(at, Math.cos(angle) * out, 0.6 + random.nextDouble() * 1.4, Math.sin(angle) * out, groundY);
        }
    }

    public void drop(Vec3 at, double groundY) {
        if (petals.size() >= capacity) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        spawn(at, (random.nextDouble() - 0.5) * 0.4, random.nextDouble() * 0.3, (random.nextDouble() - 0.5) * 0.4, groundY);
    }

    public void fall(Vec3 at, double groundY) {
        if (petals.size() >= capacity) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        spawn(at, (random.nextDouble() - 0.5) * 0.6, 0, (random.nextDouble() - 0.5) * 0.6, groundY);
        Petal petal = petals.getLast();
        double fallTime = Math.max(0, at.y - groundY) / 0.45;
        petal.life = (float) Math.min(40, fallTime + 3 + random.nextDouble() * 2);
    }

    public void fall(Vec3 position, double groundY, Vec3 breeze) {
        if (petals.size() >= capacity) return;
        fall(position, groundY);
        Petal petal = petals.getLast();
        petal.breeze = breeze;
        petal.lift = ThreadLocalRandom.current().nextFloat(0.45f, 1.4f);
    }

    public int size() {
        return petals.size();
    }

    private void spawn(Vec3 at, double vx, double vy, double vz, double groundY) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Petal petal = new Petal();
        petal.x = at.x;
        petal.y = at.y;
        petal.z = at.z;
        petal.vx = vx;
        petal.vy = vy;
        petal.vz = vz;
        petal.size = 0.07f + random.nextFloat() * 0.06f;
        petal.yaw = random.nextFloat() * 360;
        petal.tilt = random.nextFloat() * 360;
        petal.roll = random.nextFloat() * 360;
        petal.spinYaw = (random.nextFloat() - 0.5f) * 240;
        petal.spinTilt = (random.nextFloat() - 0.5f) * 420;
        petal.spinRoll = (random.nextFloat() - 0.5f) * 300;
        petal.sway = random.nextFloat() * 10;
        petal.life = 2.5f + random.nextFloat() * 2;
        petal.color = PINKS[random.nextInt(PINKS.length)];
        petal.groundY = groundY;
        petals.add(petal);
    }

    public boolean isEmpty() {
        return petals.isEmpty();
    }

    public void clear() {
        petals.clear();
    }

    public void render(World3D world, int tint, float tintAmount) {
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        render(world, tint, tintAmount, null, delta);
    }

    public void render(World3D world, int tint, float tintAmount, ClientLevel level, float delta) {
        render(world, tint, tintAmount, level, delta, Shape.PETAL);
    }

    public void render(World3D world, int tint, float tintAmount, ClientLevel level, float delta, Shape shape) {
        if (petals.isEmpty()) return;

        World3D.Mesh surface = world.mesh(World3D.Layer.TRANSLUCENT);
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        Quaternionf rotation = new Quaternionf();
        Vector3f corner = new Vector3f();
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
        Vec3 camera = world.camera();
        double drag = Math.exp(-2.4 * delta);
        double verticalDrag = Math.exp(-1.6 * delta);

        for (int i = petals.size() - 1; i >= 0; i--) {
            Petal p = petals.get(i);
            p.age += delta;
            if (p.age >= p.life) {
                petals.remove(i);
                continue;
            }

            if (level != null && p.support != null && level.getBlockState(p.support).getCollisionShape(level, p.support).isEmpty()
                && level.getFluidState(p.support).isEmpty()) {
                p.support = null;
            }
            boolean landed = level == null ? p.y <= p.groundY + 0.01 : p.support != null;
            if (!landed) {
                Vec3 before = new Vec3(p.x, p.y, p.z);
                p.vx *= drag;
                p.vz *= drag;
                p.vy = p.vy * verticalDrag - 1.1 * delta;
                p.vy = Math.max(p.vy, shape == Shape.POLLEN ? -0.23 : -(0.50 + p.lift * 0.35));
                p.sway += delta * 2.2f;
                double swing = shape == Shape.MAPLE ? 0.62 : 0.25;
                double swayX = Math.cos(p.sway) * swing;
                double swayZ = Math.sin(p.sway * 1.3) * swing;
                p.x += (p.vx + swayX + p.breeze.x * (0.72 + 0.28 * Math.sin(p.sway * 0.37))) * delta;
                p.y += p.vy * delta;
                p.z += (p.vz + swayZ + p.breeze.z * (0.75 + 0.25 * Math.cos(p.sway * 0.46))) * delta;
                p.yaw += p.spinYaw * delta;
                p.tilt += p.spinTilt * delta;
                p.roll += p.spinRoll * delta;
                if (level != null && player != null && delta > 0) {
                    Vec3 after = new Vec3(p.x, p.y, p.z);
                    BlockPos cell = BlockPos.containing(before);
                    if (!level.getBlockState(cell).isAir() || !cell.equals(BlockPos.containing(after))) {
                        var hit = level.clip(new ClipContext(before, after, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
                        if (hit.getType() != HitResult.Type.MISS) {
                            if (hit.getDirection() == net.minecraft.core.Direction.UP) {
                                p.support = hit.getBlockPos();
                                p.groundY = hit.getLocation().y;
                                p.y = p.groundY + 0.014;
                                p.life = Math.min(p.life, p.age + 3.2f);
                            } else {
                                p.x = before.x;
                                p.z = before.z;
                                p.y = before.y - 0.015;
                                p.vx *= -0.4;
                                p.vz *= -0.4;
                            }
                        }
                    }
                }
            } else {
                p.y = p.groundY + 0.01;
                p.tilt += (90 - (p.tilt % 180)) * Math.min(1, delta * 6);
            }

            float remaining = p.life - p.age;
            float alpha = Math.min(Math.min(1, p.age / 0.25f), Math.min(1, remaining / 0.9f));
            double extent = p.size * 1.6;
            if (frustum != null && !frustum.isVisible(new AABB(p.x - extent, p.y - extent, p.z - extent,
                p.x + extent, p.y + extent, p.z + extent))) continue;
            double dx = p.x - camera.x, dy = p.y - camera.y, dz = p.z - camera.z;
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            if (distanceSquared < NEAR_HIDE * NEAR_HIDE) continue;
            if (distanceSquared < NEAR_FADE * NEAR_FADE) {
                double distance = Math.sqrt(distanceSquared);
                float k = (float) ((distance - NEAR_HIDE) / (NEAR_FADE - NEAR_HIDE));
                alpha *= k * k * (3 - 2 * k);
            }
            float scale = p.age < 0.25f ? 0.4f + 0.6f * p.age / 0.25f : 1;
            float s = p.size * scale;
            int base = tintAmount > 0 ? dev.lib.Color.lerp(p.color, tint, tintAmount) : p.color;
            Vec3 center = new Vec3(p.x, p.y, p.z);

            if (shape == Shape.POLLEN) {
                float flicker = 0.58f + 0.25f * (float) Math.sin(p.sway * 1.9);
                JapanFx.glow(light, camera, center, s * 0.44, ColorFx.withAlpha(base, alpha * flicker * 0.57f));
                continue;
            }

            rotation.identity().rotateY((float) Math.toRadians(p.yaw)).rotateX((float) Math.toRadians(p.tilt)).rotateZ((float) Math.toRadians(p.roll));
            if (shape == Shape.MAPLE) {
                drawMaple(surface, rotation, corner, center, s * 1.38f, base, alpha);
                continue;
            }
            Vec3 stem = point(rotation, corner, center, 0, -s * 0.55f);
            Vec3 right = point(rotation, corner, center, s * 0.42f, -s * 0.05f);
            Vec3 rightTip = point(rotation, corner, center, s * 0.22f, s * 0.5f);
            Vec3 notch = point(rotation, corner, center, 0, s * 0.32f);
            Vec3 leftTip = point(rotation, corner, center, -s * 0.22f, s * 0.5f);
            Vec3 left = point(rotation, corner, center, -s * 0.42f, -s * 0.05f);
            corner.set(0, -s * 0.01f, s * 0.19f);
            rotation.transform(corner);
            Vec3 rib = center.add(corner.x, corner.y, corner.z);

            int deep = ColorFx.withAlpha(ColorFx.shade(base, 0.82f), alpha);
            int pale = ColorFx.withAlpha(dev.lib.Color.lerp(base, 0xFFFFFFFF, 0.45f), alpha);
            int mid = ColorFx.withAlpha(base, alpha);
            surface.triangle(rib, pale, stem, deep, right, mid);
            surface.triangle(rib, pale, right, mid, rightTip, pale);
            surface.triangle(rib, pale, rightTip, pale, notch, mid);
            surface.triangle(rib, pale, notch, mid, leftTip, pale);
            surface.triangle(rib, pale, leftTip, pale, left, deep);
            surface.triangle(rib, pale, left, deep, stem, deep);

            int glow = ColorFx.withAlpha(base, 0.18f * alpha);
            light.quad(stem, glow, right, 0, notch, glow, left, 0);
        }

        surface.submit();
        light.submit();
    }

    private static final float[] MAPLE = {
        0, -0.65f, -0.18f, -0.20f, -0.48f, -0.17f, -0.33f, 0.04f,
        -0.64f, 0.28f, -0.22f, 0.29f, -0.25f, 0.48f, -0.10f, 0.37f,
        0, 0.70f, 0.11f, 0.37f, 0.25f, 0.48f, 0.23f, 0.29f, 0.62f, 0.26f,
        0.33f, 0.06f, 0.47f, -0.16f, 0.18f, -0.20f
    };

    private static void drawMaple(World3D.Mesh mesh, Quaternionf rotation, Vector3f scratch, Vec3 center, float size, int tint, float alpha) {
        scratch.set(0, -0.02f, size * 0.13f);
        rotation.transform(scratch);
        Vec3 rib = center.add(scratch.x, scratch.y, scratch.z);
        int gold = ColorFx.withAlpha(dev.lib.Color.lerp(tint, 0xFFFFD77A, 0.32f), alpha);
        int rim = ColorFx.withAlpha(ColorFx.shade(tint, 0.78f), alpha * 0.93f);
        Vec3 last = point(rotation, scratch, center, MAPLE[MAPLE.length - 2] * size, MAPLE[MAPLE.length - 1] * size);
        for (int i = 0; i < MAPLE.length; i += 2) {
            Vec3 next = point(rotation, scratch, center, MAPLE[i] * size, MAPLE[i + 1] * size);
            mesh.triangle(rib, gold, last, rim, next, rim);
            last = next;
        }
    }

    private static Vec3 point(Quaternionf rotation, Vector3f scratch, Vec3 center, float x, float y) {
        scratch.set(x, y, 0);
        rotation.transform(scratch);
        return new Vec3(center.x + scratch.x, center.y + scratch.y, center.z + scratch.z);
    }
}
