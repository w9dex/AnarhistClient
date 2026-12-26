package dev.gfx.world;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

public final class HoloFx {
    private HoloFx() {
    }

    public static void bone(World3D.Mesh mesh, Vec3 from, Vec3 to, Vec3 right, double half, int color) {
        Vec3 axis = to.subtract(from).scale(0.5);
        if (axis.lengthSqr() < 1.0e-8) return;
        Vec3 front = axis.normalize().cross(right);
        if (front.lengthSqr() < 1.0e-8) return;
        front = front.normalize().scale(half);
        JapanFx.box(mesh, from.add(axis), right.normalize().scale(half), axis, front, color);
    }

    public static void body(World3D.Mesh mesh, BodyPose pose, Vec3 shift, int color, double grow) {
        double s = pose.scale;
        Vec3 right = pose.right;
        Vec3 pelvis = pose.pelvis.add(shift);
        Vec3 neck = pose.neck.add(shift);
        Vec3 torso = pelvis.add(neck).scale(0.5);
        JapanFx.box(mesh, torso, right.scale(0.25 * s + grow), neck.subtract(pelvis).scale(0.5).add(pose.up.scale(grow)),
            pose.forward.scale(0.125 * s + grow), color);
        Vec3 head = neck.add(pose.up.scale(0.25 * s));
        JapanFx.box(mesh, head, right.scale(0.25 * s + grow), pose.up.scale(0.25 * s + grow), pose.forward.scale(0.25 * s + grow), color);
        double limb = 0.125 * s + grow;
        bone(mesh, pose.rightShoulder.add(shift), pose.rightHand.add(shift), right, limb, color);
        bone(mesh, pose.leftShoulder.add(shift), pose.leftHand.add(shift), right, limb, color);
        bone(mesh, pose.rightHip.add(shift), pose.rightFoot.add(shift), right, limb, color);
        bone(mesh, pose.leftHip.add(shift), pose.leftFoot.add(shift), right, limb, color);
    }

    private static double hash(long seed) {
        seed = (seed ^ (seed >>> 33)) * 0xff51afd7ed558ccdL;
        seed = (seed ^ (seed >>> 33)) * 0xc4ceb9fe1a85ec53L;
        seed ^= seed >>> 33;
        return (seed & 0xFFFFFFL) / (double) 0xFFFFFF;
    }

    public static void hologram(World3D.Mesh glow, BodyPose pose, Vec3 shift, int color, float alpha, float glitch, float time, long seed) {
        double s = pose.scale;
        long frame = (long) (time * 24);
        double flicker = 0.88 + 0.12 * Math.sin(time * 47 + seed);
        if (glitch > 0.2f && hash(frame * 31 + seed) < glitch * 0.18) flicker *= 0.25;
        float a = (float) (alpha * flicker);

        int core = Color.multiplyAlpha(color, a * 0.42f);
        body(glow, pose, shift, core, 0);
        body(glow, pose, shift, Color.multiplyAlpha(color, a * 0.12f), 0.05 * s);

        double tear = (0.025 + 0.11 * glitch) * s * (0.6 + 0.8 * hash(frame + seed * 7));
        if (glitch > 0.02f) {
            Vec3 side = pose.right.scale(tear);
            body(glow, pose, shift.add(side), Color.multiplyAlpha(0xFFFF2A55, a * 0.22f * (0.4f + glitch)), 0);
            body(glow, pose, shift.subtract(side), Color.multiplyAlpha(0xFF2AE6FF, a * 0.22f * (0.4f + glitch)), 0);
        }

        if (glitch > 0.15f && hash(frame * 13 + seed) < 0.35 + glitch * 0.5) {
            double bandY = 0.2 + hash(frame * 17 + seed) * 1.5;
            double bandH = 0.08 + 0.18 * hash(frame * 19 + seed);
            double slide = (hash(frame * 23 + seed) - 0.5) * 0.7 * glitch * s;
            Vec3 center = pose.point(slide / s, bandY, 0).add(shift);
            JapanFx.box(glow, center, pose.right.scale(0.3 * s), pose.up.scale(bandH * s / 2), pose.forward.scale(0.16 * s),
                Color.multiplyAlpha(Color.lerp(color, 0xFFFFFFFF, 0.3f), a * 0.4f));
        }

        int shards = (int) (glitch * 9);
        for (int i = 0; i < shards; i++) {
            long k = frame / 2 * 97 + i * 131L + seed;
            double side = (hash(k) - 0.5) * 1.2;
            double height = hash(k + 1) * 2.0;
            double ahead = (hash(k + 2) - 0.5) * 0.8;
            double size = 0.03 + 0.07 * hash(k + 3);
            int tint = switch ((int) (hash(k + 4) * 3)) {
                case 0 -> 0xFFFF2A55;
                case 1 -> 0xFF2AE6FF;
                default -> color;
            };
            Vec3 at = pose.point(side, height, ahead).add(shift);
            JapanFx.box(glow, at, pose.right.scale(size * s * 1.8), pose.up.scale(size * s * 0.5), pose.forward.scale(size * s),
                Color.multiplyAlpha(tint, a * 0.65f));
        }

        Vec3 feet = pose.origin.add(shift);
        for (int i = 0; i < 3; i++) {
            double t = (time * 0.55 + i / 3.0) % 1.0;
            double fade = Math.sin(t * Math.PI);
            Vec3 at = feet.add(pose.up.scale(t * 2.05 * s));
            JapanFx.ring(glow, at, 0.42 * s, 0.035 * s, Color.multiplyAlpha(color, (float) (a * 0.55 * fade)), 24);
        }
    }

    public static Vec3 cablePoint(Vec3 from, Vec3 to, double sag, double t) {
        Vec3 point = from.lerp(to, t);
        return point.add(0, -sag * 4 * t * (1 - t), 0);
    }

    public static void cable(World3D.Mesh glow, Vec3 camera, Vec3 from, Vec3 to, double sag, double width, int colorFrom, int colorTo, int segments) {
        Vec3 previous = from;
        for (int i = 1; i <= segments; i++) {
            double t = i / (double) segments;
            Vec3 point = cablePoint(from, to, sag, t);
            int c0 = Color.lerp(colorFrom, colorTo, (float) ((i - 1) / (double) segments));
            int c1 = Color.lerp(colorFrom, colorTo, (float) t);
            JapanFx.streak(glow, camera, previous, point, width * 3, Color.multiplyAlpha(c0, 0.18f), Color.multiplyAlpha(c1, 0.18f));
            JapanFx.streak(glow, camera, previous, point, width, c0, c1);
            previous = point;
        }
    }

    public static void clock(World3D.Mesh glow, Vec3 center, double radius, float progress, float time, int color, float alpha) {
        int dim = Color.multiplyAlpha(color, alpha * 0.35f);
        JapanFx.ring(glow, center, radius, 0.035, dim, 48);
        JapanFx.ring(glow, center, radius * 0.72, 0.02, Color.multiplyAlpha(color, alpha * 0.18f), 40);
        double spin = time * 0.6;
        for (int i = 0; i < 12; i++) {
            double angle = spin + Math.PI * 2 * i / 12;
            Vec3 dir = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            double inner = i % 3 == 0 ? 0.78 : 0.86;
            Vec3 a = center.add(dir.scale(radius * inner));
            Vec3 b = center.add(dir.scale(radius * 0.97));
            Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(i % 3 == 0 ? 0.025 : 0.014);
            int c = Color.multiplyAlpha(color, alpha * (i % 3 == 0 ? 0.8f : 0.45f));
            glow.quad(a.subtract(side), c, b.subtract(side), c, b.add(side), c, a.add(side), c);
        }
        progress = Math.clamp(progress, 0, 1);
        int steps = Math.max(1, (int) (64 * progress));
        double start = -Math.PI / 2;
        double outer = radius * 1.0;
        double inner = radius * 0.9;
        for (int i = 0; i < steps; i++) {
            double a0 = start + Math.PI * 2 * progress * i / steps;
            double a1 = start + Math.PI * 2 * progress * (i + 1) / steps;
            float f0 = (float) i / steps;
            float f1 = (float) (i + 1) / steps;
            int c0 = Color.multiplyAlpha(color, alpha * (0.25f + 0.75f * f0));
            int c1 = Color.multiplyAlpha(color, alpha * (0.25f + 0.75f * f1));
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            glow.quad(center.add(d0.scale(inner)), c0, center.add(d1.scale(inner)), c1, center.add(d1.scale(outer)), c1, center.add(d0.scale(outer)), c0);
        }
        double head = start + Math.PI * 2 * progress;
        Vec3 dir = new Vec3(Math.cos(head), 0, Math.sin(head));
        Vec3 tip = center.add(dir.scale(radius * 0.95));
        Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(0.03);
        int bright = Color.multiplyAlpha(Color.lerp(color, 0xFFFFFFFF, 0.4f), alpha);
        glow.quad(center.subtract(side), Color.multiplyAlpha(bright, 0.2f), tip.subtract(side.scale(0.3)), bright,
            tip.add(side.scale(0.3)), bright, center.add(side), Color.multiplyAlpha(bright, 0.2f));
        JapanFx.disc(glow, tip, new Vec3(1, 0, 0), new Vec3(0, 0, 1), 0.09, bright, Color.withAlpha(bright, 0), 12);
    }
}
