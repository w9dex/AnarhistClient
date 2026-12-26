package dev.gfx.world.angel;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

final class AngelLight {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int WARM = 0xFFFFF0D4;
    private static final int GOLD = 0xFFFFC66A;
    private static final int HALO = 0xFFF7FCB8;
    private static final int HALO_GLOW = 0xFFDDEE78;
    static final int RAYS = 28;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private AngelLight() {
    }

    static void halo(FxMesh solid, FxMesh glow, Vec3 camera, Vec3 center, Vec3 right, Vec3 back, double scale, float seconds, float alpha, float glare) {
        double tilt = Math.toRadians(14);
        Vec3 depth = back.scale(Math.cos(tilt)).add(UP.scale(Math.sin(tilt)));
        Vec3 axis = UP.scale(Math.cos(tilt)).subtract(back.scale(Math.sin(tilt)));
        double major = 0.28 * scale * (1 + 0.1 * glare);
        solid.style(FxMesh.HALO, 1, Color.withAlpha(HALO, alpha), 0);
        solid.torus(center, right, depth, axis, major, 0.032 * scale, 44, 10);
        glow.style(FxMesh.SHELL, 2, Color.withAlpha(HALO_GLOW, 0.55f * alpha), 0.2f);
        glow.torus(center, right, depth, axis, major, 0.1 * scale, 44, 10);
        glow.style(FxMesh.SHELL, 3, Color.withAlpha(HALO_GLOW, 0.2f * alpha * (1 + glare)), 0);
        glow.torus(center, right, depth, axis, major, 0.22 * scale, 36, 8);
        glow.style(FxMesh.SHELL, 4, Color.withAlpha(HALO_GLOW, 0.12f * alpha), 0);
        glow.sphere(center, major * 1.9, 8, 14);
        for (int i = 0; i < 6; i++) {
            double angle = seconds * 1.3 + i * Math.PI * 2 / 6;
            Vec3 at = center.add(right.scale(Math.cos(angle) * major)).add(depth.scale(Math.sin(angle) * major));
            float twinkle = 0.5f + 0.5f * (float) Math.sin(seconds * 7 + i * 2.1);
            Vec3[] axes = FxMesh.tumble(seconds * 2 + i, seconds * 1.4 + i * 0.7, seconds);
            glow.style(FxMesh.TUBE, 20 + i, Color.withAlpha(WHITE, alpha * (0.4f + 0.6f * twinkle)), 0.6f);
            glow.sparkle(at, axes[0], axes[1], axes[2], 0.12 * scale, 0.012 * scale);
        }
    }

    static void sphere(FxMesh glow, Vec3 center, double radius, int color, float hardness) {
        glow.style(FxMesh.SHELL, 9, color, hardness);
        glow.sphere(center, radius, 12, 22);
    }

    static void sigil(FxMesh glow, Vec3 ground, double scale, float seconds, float alpha, float flash) {
        double size = 2.3 * scale * (1 + 0.5 * flash);
        Vec3 east = new Vec3(1, 0, 0);
        Vec3 south = new Vec3(0, 0, 1);
        glow.style(FxMesh.SIGIL, 77, Color.withAlpha(Color.lerp(GOLD, WHITE, 0.35f + 0.5f * flash), alpha), 0);
        glow.sprite(ground, east, south, size, UP);
        glow.style(FxMesh.SHELL, 78, Color.withAlpha(WHITE, 0.8f * alpha), 0.8f);
        glow.torus(ground.add(0, 0.02, 0), east, south, UP, size * 0.96, 0.03 * scale, 96, 6);
        glow.style(FxMesh.SHELL, 79, Color.withAlpha(GOLD, 0.55f * alpha), 0.6f);
        glow.torus(ground.add(0, 0.02, 0), east, south, UP, size * 0.6, 0.022 * scale, 72, 6);
        double lift = 0.25 * scale + Math.sin(seconds * 2) * 0.05 * scale;
        double turn = seconds * 0.6;
        Vec3 a = new Vec3(Math.cos(turn), 0, Math.sin(turn));
        Vec3 b = new Vec3(-Math.sin(turn), 0, Math.cos(turn));
        glow.style(FxMesh.SHELL, 80, Color.withAlpha(WARM, 0.45f * alpha), 0.7f);
        glow.torus(ground.add(0, lift, 0), a, b, UP, size * 0.78, 0.014 * scale, 80, 5);
        glow.style(FxMesh.TUBE, 81, Color.withAlpha(Color.lerp(GOLD, WARM, 0.5f), 0.22f * alpha * (1 + flash)), 0);
        glow.tube(ground, ground.add(0, 1.5 * scale * (1 + flash), 0), size * 0.96, size * 0.9, 48, 4);
    }

    static void cross(FxMesh glow, Vec3 camera, Vec3 center, Vec3 right, double ground, double scale, float k, float seconds, float[] rayLengths,
                      Vec3[] rayDirections) {
        float grow = (float) easeOutBack(clamp(k * 3.5f));
        float fade = k < 0.5f ? 1 : 1 - ease((k - 0.5f) / 0.5f);
        float flicker = 0.92f + 0.08f * (float) Math.sin(seconds * 37);
        Vec3 depth = right.cross(UP).normalize();
        Vec3 heart = center.add(0, 0.35 * scale, 0);
        double clearance = ground + 0.12;

        glow.style(FxMesh.SHELL, 30, Color.withAlpha(WARM, 0.3f * fade), 0);
        glow.sphere(heart, 2.6 * scale * grow, 10, 18);
        sphere(glow, heart, 1.3 * scale * grow, Color.withAlpha(WARM, 0.5f * fade), 0.15f);
        sphere(glow, heart, 0.55 * scale * grow, Color.withAlpha(WHITE, fade * flicker), 0.9f);

        double reach = 4.6 * scale * grow;
        arm(glow, heart, UP, reach, scale, grow, fade, flicker);
        arm(glow, heart, UP.scale(-1), Math.max(0, Math.min(3.6 * scale * grow, heart.y - clearance)), scale, grow, fade, flicker);
        arm(glow, heart, right, 3.5 * scale * grow, scale, grow, fade, flicker);
        arm(glow, heart, right.scale(-1), 3.5 * scale * grow, scale, grow, fade, flicker);

        float ringIn = (float) easeOutBack(clamp(k * 2.6f));
        double major = 1.45 * scale * ringIn;
        glow.style(FxMesh.SHELL, 34, Color.withAlpha(WHITE, 0.95f * fade), 0.85f);
        glow.torus(heart, right, UP, depth, major, 0.05 * scale, 72, 8);
        glow.style(FxMesh.SHELL, 35, Color.withAlpha(GOLD, 0.4f * fade), 0.1f);
        glow.torus(heart, right, UP, depth, major, 0.2 * scale, 56, 8);

        float gyroIn = clamp((k - 0.08f) * 3);
        if (gyroIn > 0) {
            double spin = seconds * 1.4;
            Vec3 turned = right.scale(Math.cos(spin)).add(depth.scale(Math.sin(spin)));
            Vec3 normal = turned.cross(UP).normalize();
            glow.style(FxMesh.SHELL, 36, Color.withAlpha(WARM, 0.6f * fade * gyroIn), 0.8f);
            glow.torus(heart, turned, UP, normal, major * 1.25, 0.03 * scale, 64, 6);
        }

        for (int i = 0; i < RAYS; i++) {
            Vec3 direction = rayDirections[i];
            double length = rayLengths[i] * scale * grow;
            if (direction.y < 0) length = Math.min(length, (heart.y - clearance) / -direction.y);
            if (length < 0.4 * scale) continue;
            float twinkle = 0.5f + 0.5f * (float) Math.sin(seconds * 8 + i * 1.7);
            glow.style(FxMesh.TUBE, 40 + i, Color.withAlpha(WARM, 0.55f * fade * twinkle), 0.5f);
            glow.tube(heart.add(direction.scale(0.3 * scale)), heart.add(direction.scale(length)), 0.065 * scale, 0.004, 6, 3);
        }
    }

    private static void arm(FxMesh glow, Vec3 heart, Vec3 direction, double length, double scale, float grow, float fade, float flicker) {
        if (length < 0.2 * scale) return;
        Vec3 end = heart.add(direction.scale(length));
        glow.style(FxMesh.TUBE, 32, Color.withAlpha(GOLD, 0.55f * fade), 0);
        glow.tube(heart, end, 0.75 * scale * grow, 0.08 * scale, 12, 6);
        glow.style(FxMesh.TUBE, 33, Color.withAlpha(WHITE, fade * flicker), 1);
        glow.tube(heart, end, 0.18 * scale * grow, 0.015 * scale, 8, 6);
    }

    static void pillar(FxMesh glow, Vec3 from, Vec3 to, double radius, int outer, int inner) {
        glow.style(FxMesh.TUBE, 50, outer, 0.1f);
        glow.tube(from, to, radius, radius * 0.25, 12, 6);
        glow.style(FxMesh.TUBE, 51, inner, 1);
        glow.tube(from, to, radius * 0.24, radius * 0.04, 8, 6);
    }

    static float clamp(float t) {
        return Math.max(0, Math.min(1, t));
    }

    static float ease(float t) {
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    static double easeOutBack(float t) {
        double c1 = 1.70158, c3 = c1 + 1;
        return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
    }
}
