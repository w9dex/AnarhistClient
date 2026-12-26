package dev.gfx.world;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

public final class JapanFx {
    public static final Vec3 UP = new Vec3(0, 1, 0);

    private JapanFx() {
    }

    public static Vec3[] billboard(Vec3 camera, Vec3 at) {
        Vec3 toCamera = camera.subtract(at);
        if (toCamera.lengthSqr() < 1.0e-6) toCamera = new Vec3(0, 0, 1);
        toCamera = toCamera.normalize();
        Vec3 right = toCamera.cross(UP);
        right = right.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(toCamera).normalize();
        return new Vec3[] { right, up };
    }

    public static void glow(World3D.Mesh mesh, Vec3 camera, Vec3 at, double radius, int color) {
        Vec3[] axes = billboard(camera, at);
        disc(mesh, at, axes[0], axes[1], radius, color, Color.withAlpha(color, 0), 16);
    }

    public static void disc(World3D.Mesh mesh, Vec3 center, Vec3 axisA, Vec3 axisB, double radius, int inner, int outer, int segments) {
        disc(mesh, center.x, center.y, center.z, axisA.x, axisA.y, axisA.z, axisB.x, axisB.y, axisB.z, radius, inner, outer, segments);
    }

    public static void disc(World3D.Mesh mesh, double centerX, double centerY, double centerZ, double axisAX, double axisAY, double axisAZ,
                            double axisBX, double axisBY, double axisBZ, double radius, int inner, int outer, int segments) {
        double previousX = centerX + axisAX * radius;
        double previousY = centerY + axisAY * radius;
        double previousZ = centerZ + axisAZ * radius;
        for (int i = 1; i <= segments; i++) {
            double angle = Math.PI * 2 * i / segments;
            double along = Math.cos(angle) * radius;
            double across = Math.sin(angle) * radius;
            double x = centerX + axisAX * along + axisBX * across;
            double y = centerY + axisAY * along + axisBY * across;
            double z = centerZ + axisAZ * along + axisBZ * across;
            mesh.triangle(centerX, centerY, centerZ, inner, previousX, previousY, previousZ, outer, x, y, z, outer);
            previousX = x;
            previousY = y;
            previousZ = z;
        }
    }

    public static void ring(World3D.Mesh mesh, Vec3 center, double radius, double width, int color, int segments) {
        int clear = Color.withAlpha(color, 0);
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            mesh.quad(center.add(d0.scale(radius - width)), clear, center.add(d1.scale(radius - width)), clear,
                center.add(d1.scale(radius)), color, center.add(d0.scale(radius)), color);
            mesh.quad(center.add(d0.scale(radius)), color, center.add(d1.scale(radius)), color,
                center.add(d1.scale(radius + width)), clear, center.add(d0.scale(radius + width)), clear);
        }
    }

    public static void waveShell(World3D.Mesh mesh, Vec3 camera, Vec3 center, double radius, int color) {
        Vec3 observer = camera.subtract(center);
        if (observer.lengthSqr() < 1.0e-4) return;
        final int rings = 14;
        final int segments = 36;
        Vec3[] directions = new Vec3[(rings + 1) * segments];
        int[] colors = new int[directions.length];
        for (int row = 0; row <= rings; row++) {
            double latitude = (row / (double) rings - 0.5) * Math.PI;
            double height = Math.sin(latitude);
            double horizontal = Math.cos(latitude);
            for (int column = 0; column < segments; column++) {
                double angle = Math.PI * 2 * column / segments;
                int index = row * segments + column;
                Vec3 normal = new Vec3(Math.cos(angle) * horizontal, height, Math.sin(angle) * horizontal);
                Vec3 displacement = normal.scale(radius);
                directions[index] = center.add(displacement);
                Vec3 eyeRay = observer.subtract(displacement).normalize();
                double grazing = 1 - Math.abs(normal.dot(eyeRay));
                double uneven = 0.78 + 0.22 * Math.sin(angle * 7 + latitude * 4);
                colors[index] = Color.multiplyAlpha(color, (float) (Math.pow(grazing, 5) * uneven * 0.75));
            }
        }
        for (int row = 0; row < rings; row++) {
            for (int column = 0; column < segments; column++) {
                int a = row * segments + column;
                int b = row * segments + (column + 1) % segments;
                int c = b + segments;
                int d = a + segments;
                mesh.quad(directions[a], colors[a], directions[b], colors[b],
                    directions[c], colors[c], directions[d], colors[d]);
            }
        }
    }
    public static void streak(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 to, double width, int colorFrom, int colorTo) {
        Vec3 direction = to.subtract(from);
        if (direction.lengthSqr() < 1.0e-8) return;
        Vec3 toCamera = camera.subtract(from.add(to).scale(0.5));
        Vec3 side = direction.cross(toCamera);
        if (side.lengthSqr() < 1.0e-8) return;
        Vec3 outer = side.normalize().scale(width / 2 * 1.25);
        Vec3 inner = outer.scale(0.45);
        int clearFrom = Color.withAlpha(colorFrom, 0);
        int clearTo = Color.withAlpha(colorTo, 0);
        mesh.quad(from.subtract(inner), colorFrom, to.subtract(inner), colorTo, to.add(inner), colorTo, from.add(inner), colorFrom);
        mesh.quad(from.add(inner), colorFrom, to.add(inner), colorTo, to.add(outer), clearTo, from.add(outer), clearFrom);
        mesh.quad(from.subtract(outer), clearFrom, to.subtract(outer), clearTo, to.subtract(inner), colorTo, from.subtract(inner), colorFrom);
    }

    public static void beam(World3D.Mesh mesh, Vec3 bottom, double height, double radius, int color, int sides) {
        int clear = Color.withAlpha(color, 0);
        for (int i = 0; i < sides; i++) {
            double a0 = Math.PI * 2 * i / sides;
            double a1 = Math.PI * 2 * (i + 1) / sides;
            Vec3 p0 = bottom.add(Math.cos(a0) * radius, 0, Math.sin(a0) * radius);
            Vec3 p1 = bottom.add(Math.cos(a1) * radius, 0, Math.sin(a1) * radius);
            mesh.quad(p0, color, p1, color, p1.add(0, height, 0), clear, p0.add(0, height, 0), clear);
        }
    }

    public static void box(World3D.Mesh mesh, Vec3 center, Vec3 ax, Vec3 ay, Vec3 az, int color) {
        Vec3[] corners = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = center.add(ax.scale((i & 1) == 0 ? -1 : 1)).add(ay.scale((i & 2) == 0 ? -1 : 1)).add(az.scale((i & 4) == 0 ? -1 : 1));
        }
        int top = ColorFx.shade(color, 1.15f);
        int side = color;
        int dark = ColorFx.shade(color, 0.7f);
        int bottom = ColorFx.shade(color, 0.5f);
        mesh.quad(corners[2], top, corners[3], top, corners[7], top, corners[6], top);
        mesh.quad(corners[0], bottom, corners[4], bottom, corners[5], bottom, corners[1], bottom);
        mesh.quad(corners[0], dark, corners[1], dark, corners[3], side, corners[2], side);
        mesh.quad(corners[4], dark, corners[6], side, corners[7], side, corners[5], dark);
        mesh.quad(corners[0], dark, corners[2], side, corners[6], side, corners[4], dark);
        mesh.quad(corners[1], dark, corners[5], dark, corners[7], side, corners[3], side);
    }

    public static int saturate(int color, float minSaturation) {
        float[] hsv = Color.toHsv(color);
        if (hsv[1] >= minSaturation) return color;
        return Color.withAlpha(Color.hsv(hsv[0], minSaturation, Math.max(hsv[2], 0.9f)), Color.alpha(color));
    }

    public static void soul(World3D.Mesh light, Vec3 camera, Vec3[] trail, double size, int color) {
        int deep = saturate(color, 0.8f);
        int n = trail.length;
        for (int i = n - 2; i >= 0; i--) {
            float f0 = 1 - (float) i / n;
            float f1 = 1 - (float) (i + 1) / n;
            float fade = (f0 + f1) / 2;
            double width = size * 2.2 * (0.15 + 0.85 * fade * fade);
            streak(light, camera, trail[i + 1], trail[i], width * 2.2,
                Color.multiplyAlpha(deep, 0.16f * f1 * f1), Color.multiplyAlpha(deep, 0.16f * f0 * f0));
            streak(light, camera, trail[i + 1], trail[i], width,
                Color.multiplyAlpha(deep, 0.55f * f1 * f1), Color.multiplyAlpha(deep, 0.55f * f0 * f0));
        }
        glow(light, camera, trail[0], size * 4.5, Color.multiplyAlpha(deep, 0.22f));
        glow(light, camera, trail[0], size * 2.2, Color.multiplyAlpha(deep, 0.6f));
        glow(light, camera, trail[0], size * 0.9, Color.multiplyAlpha(Color.lerp(deep, Color.withAlpha(0xFFFFFFFF, Color.alpha(deep)), 0.35f), 0.9f));
    }
}
