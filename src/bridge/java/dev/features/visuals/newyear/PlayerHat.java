package dev.features.visuals.newyear;

import dev.core.event.render.WorldRenderEvent;
import dev.game.rotation.RotationProcess;
import dev.gfx.world.BodyPose;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

public final class PlayerHat {
    private static final int RINGS = 16;
    private static final int AROUND = 28;
    private static final Vec3 LIGHT = new Vec3(0.35, 1, 0.45).normalize();
    private static final int CLOTH = 0xD8262E;
    private static final int FUR = 0xF6F8FF;

    private final Map<Integer, double[]> swings = new HashMap<>();
    private long lastNanos;

    public void render(WorldRenderEvent event, boolean others) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.nanoTime();
        float delta = lastNanos == 0 ? 0 : Math.min((now - lastNanos) / 1.0e9f, 0.1f);
        lastNanos = now;
        for (AbstractClientPlayer player : mc.level.players()) {
            boolean self = player == mc.player;
            if (!self && !others && !dev.features.combat.FriendsModule.visualsFor(player)) continue;
            if (player.isInvisible() || player.isSpectator()) continue;
            if (self && mc.options.getCameraType().isFirstPerson()) continue;
            draw(event.world, player, self, event.partialTicks, delta);
        }
        if (swings.size() > 64) swings.clear();
    }

    private void draw(World3D world, Player player, boolean self, float partialTicks, float delta) {
        Vec3 feet = player.getPosition(partialTicks);
        float yaw;
        float pitch;
        if (self && RotationProcess.get().isSilent()) {
            yaw = RotationProcess.get().getInterpolatedYaw(partialTicks);
            pitch = RotationProcess.get().getInterpolatedPitch(partialTicks);
        } else {
            yaw = player.getViewYRot(partialTicks);
            pitch = player.getViewXRot(partialTicks);
        }

        float scale = player.getScale();
        double modelPixel = 0.9375 / 16;
        double neckHeight = (player.isCrouching() ? 20.5 : 24) * modelPixel * scale;
        Vec3 neck = feet.add(0, neckHeight, 0);
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(forward).normalize();
        if (player.isFallFlying() || player.getSwimAmount(partialTicks) > 0) {
            BodyPose pose = BodyPose.of(player, partialTicks);
            neck = pose.point(0, neckHeight / scale, 0);
            up = pose.up;
            forward = pose.forward;
            right = pose.right;
        }
        Vec3 base = neck.add(up.scale(6.4 * modelPixel * scale));
        double headSize = 1;
        BodyPose pose = BodyPose.of(player, partialTicks);
        if (pose.character) {
            headSize = pose.headScale;
            base = pose.headTop.subtract(up.scale(1.6 * modelPixel * scale * headSize));
        }
        double s = scale * headSize;

        double[] swing = swings.computeIfAbsent(player.getId(), id -> new double[] { 0, 0, 0, 0, Double.NaN, 0, 0 });
        if (!Double.isNaN(swing[4]) && delta > 0) {
            Vec3 moved = new Vec3(base.x - swing[4], base.y - swing[5], base.z - swing[6]);
            double side = moved.dot(right) / delta;
            double ahead = moved.dot(forward) / delta;
            double vertical = moved.dot(up) / delta;
            swing[2] += (-side * 0.6) * delta * 10;
            swing[3] += (-ahead * 0.6 + Math.abs(vertical) * 0.2) * delta * 10;
        }
        swing[4] = base.x;
        swing[5] = base.y;
        swing[6] = base.z;
        for (int i = 0; i < 2; i++) {
            swing[2 + i] += (-swing[i] * 60 - swing[2 + i] * 5) * delta;
            swing[i] = Math.clamp(swing[i] + swing[2 + i] * delta, -0.8, 0.8);
        }
        double swingSide = swing[0];
        double swingBack = swing[1];

        World3D.Mesh mesh = world.mesh(World3D.Layer.SURFACE);
        Vec3 back = forward.scale(-1);

        double radius0 = 0.30 * s;
        Vec3[][] ring = new Vec3[RINGS + 1][AROUND + 1];
        Vec3[][] normal = new Vec3[RINGS + 1][AROUND + 1];
        Vec3 tip = base;
        for (int i = 0; i <= RINGS; i++) {
            double t = (double) i / RINGS;
            Vec3 center = spine(base, up, back, right, t, s, swingSide, swingBack);
            Vec3 ahead = spine(base, up, back, right, Math.min(1, t + 0.02), s, swingSide, swingBack).subtract(spine(base, up, back, right, Math.max(0, t - 0.02), s, swingSide, swingBack));
            Vec3 tangent = ahead.lengthSqr() < 1.0e-9 ? up : ahead.normalize();
            Vec3 axisA = right.subtract(tangent.scale(right.dot(tangent))).normalize();
            Vec3 axisB = tangent.cross(axisA).normalize();
            double r = radius0 * Math.pow(1 - t, 0.85) + 0.03 * s;
            for (int j = 0; j <= AROUND; j++) {
                double angle = Math.PI * 2 * j / AROUND;
                Vec3 out = axisA.scale(Math.cos(angle)).add(axisB.scale(Math.sin(angle)));
                double fold = 1 + 0.04 * Math.sin(angle * 3 + t * 5) * Math.sin(t * Math.PI);
                ring[i][j] = center.add(out.scale(r * fold));
                normal[i][j] = out;
            }
            if (i == RINGS) tip = center;
        }
        for (int i = 0; i < RINGS; i++) {
            for (int j = 0; j < AROUND; j++) {
                mesh.quad(ring[i][j], cloth(normal[i][j], i), ring[i][j + 1], cloth(normal[i][j + 1], i),
                    ring[i + 1][j + 1], cloth(normal[i + 1][j + 1], i + 1), ring[i + 1][j], cloth(normal[i + 1][j], i + 1));
            }
        }

        int brimAround = 36;
        int brimTube = 10;
        double major = radius0 + 0.012 * s;
        double minor = 0.075 * s;
        Vec3[][] brim = new Vec3[brimAround + 1][brimTube + 1];
        Vec3[][] brimNormal = new Vec3[brimAround + 1][brimTube + 1];
        for (int i = 0; i <= brimAround; i++) {
            double a = Math.PI * 2 * i / brimAround;
            Vec3 out = right.scale(Math.cos(a)).add(forward.scale(Math.sin(a)));
            for (int j = 0; j <= brimTube; j++) {
                double b = Math.PI * 2 * j / brimTube;
                Vec3 n = out.scale(Math.cos(b)).add(up.scale(Math.sin(b)));
                double lump = 1 + 0.18 * noise(i * 0.9 + j * 2.3) - 0.06;
                brim[i][j] = base.add(out.scale(major)).add(n.scale(minor * lump)).add(up.scale(0.01 * s));
                brimNormal[i][j] = n;
            }
        }
        for (int i = 0; i < brimAround; i++) {
            for (int j = 0; j < brimTube; j++) {
                mesh.quad(brim[i][j], fur(brimNormal[i][j]), brim[i + 1][j], fur(brimNormal[i + 1][j]),
                    brim[i + 1][j + 1], fur(brimNormal[i + 1][j + 1]), brim[i][j + 1], fur(brimNormal[i][j + 1]));
            }
        }

        int lat = 10;
        int lon = 16;
        double ball = 0.09 * s;
        Vec3[][] pom = new Vec3[lat + 1][lon + 1];
        Vec3[][] pomNormal = new Vec3[lat + 1][lon + 1];
        for (int i = 0; i <= lat; i++) {
            double phi = Math.PI * i / lat;
            for (int j = 0; j <= lon; j++) {
                double theta = Math.PI * 2 * j / lon;
                Vec3 n = up.scale(Math.cos(phi)).add(right.scale(Math.sin(phi) * Math.cos(theta))).add(forward.scale(Math.sin(phi) * Math.sin(theta)));
                double lump = 1 + 0.16 * noise(i * 1.7 + j * 0.9 + 40) - 0.05;
                pom[i][j] = tip.add(n.scale(ball * lump));
                pomNormal[i][j] = n;
            }
        }
        for (int i = 0; i < lat; i++) {
            for (int j = 0; j < lon; j++) {
                mesh.quad(pom[i][j], fur(pomNormal[i][j]), pom[i][j + 1], fur(pomNormal[i][j + 1]),
                    pom[i + 1][j + 1], fur(pomNormal[i + 1][j + 1]), pom[i + 1][j], fur(pomNormal[i + 1][j]));
            }
        }
        mesh.submit();
    }

    private static Vec3 spine(Vec3 base, Vec3 up, Vec3 back, Vec3 right, double t, double s, double swingSide, double swingBack) {
        double rise = (0.46 * t - 0.2 * t * t * t) * s;
        double lean = 0.3 * Math.pow(t, 2.2) * s;
        double flop = Math.pow(t, 2.5) * s;
        return base.add(up.scale(rise)).add(back.scale(lean + swingBack * 0.25 * flop)).add(right.scale(swingSide * 0.3 * flop));
    }

    private static int cloth(Vec3 normal, int ring) {
        double light = 0.5 + 0.55 * Math.max(0, normal.dot(LIGHT));
        light *= 1 - 0.25 * Math.pow((double) ring / RINGS, 2);
        return shade(CLOTH, light);
    }

    private static int fur(Vec3 normal) {
        double light = 0.68 + 0.36 * Math.max(0, normal.dot(LIGHT));
        return shade(FUR, light);
    }

    private static int shade(int rgb, double light) {
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * light);
        int g = (int) Math.min(255, ((rgb >> 8) & 255) * light);
        int b = (int) Math.min(255, (rgb & 255) * light);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static double noise(double t) {
        int i = (int) Math.floor(t);
        double f = t - i;
        double u = f * f * (3 - 2 * f);
        return hash(i) + (hash(i + 1) - hash(i)) * u;
    }

    private static double hash(int i) {
        int n = i * 374761393 + 668265263;
        n = (n ^ (n >>> 13)) * 1274126177;
        return ((n ^ (n >>> 16)) & 0xFFFFFF) / (double) 0xFFFFFF;
    }
}
