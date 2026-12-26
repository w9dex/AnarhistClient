package dev.gfx.world.angel;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

final class AngelWings {
    private record Row(double from, double to, int count, double angleIn, double angleOut, double lengthIn, double lengthOut, double bulge,
                       double widthIn, double widthOut, double layer, double drop, int seed) {
    }

    private static final Row[] ROWS = {
        new Row(0.52, 1.0, 10, -72, 6, 1.75, 1.6, 0.6, 0.44, 0.34, 0.0, 0.0, 11),
        new Row(0.06, 0.52, 12, -97, -76, 1.55, 1.85, 0.0, 0.5, 0.46, 0.035, 0.0, 37),
        new Row(0.0, 0.08, 3, -103, -98, 1.35, 1.4, 0.0, 0.52, 0.5, 0.06, 0.0, 59),
        new Row(0.04, 0.93, 15, -100, -28, 0.9, 0.62, 0.0, 0.4, 0.32, 0.085, 0.04, 71),
        new Row(0.03, 0.86, 15, -104, -45, 0.55, 0.4, 0.0, 0.34, 0.28, 0.12, 0.02, 97),
        new Row(0.0, 0.96, 20, -110, -60, 0.32, 0.24, 0.0, 0.27, 0.22, 0.15, -0.05, 113),
    };
    private static final int ROWS_ALONG = 6;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int CREAM = 0xFFFFF6E6;
    private static final int WARM = 0xFFFFEFD2;
    private static final int GOLD = 0xFFF0BE62;

    private final double[] frame = new double[9];
    private double scale;
    private double floor;
    private int side;
    private double cos;
    private double sin;
    private double sweep;
    private double armSx;
    private double armSy;
    private double armCx;
    private double armCy;
    private double armTx;
    private double armTy;

    void render(FxMesh solid, FxMesh glow, Vec3 camera, Vec3 shoulder, Vec3 right, Vec3 back, double scale, float seconds, float unfold, float glare,
                float alpha, double flap, double floor) {
        this.scale = scale;
        this.floor = floor;
        frame[0] = shoulder.x;
        frame[1] = shoulder.y;
        frame[2] = shoulder.z;
        frame[3] = right.x;
        frame[5] = right.z;
        frame[6] = back.x;
        frame[7] = back.y;
        frame[8] = back.z;
        armSx = 0.08 * scale;
        armSy = 0.02 * scale;
        armCx = lerp(0.3, 0.9 + 0.08 * glare, unfold) * scale;
        armCy = lerp(0.35, 1.05 + 0.1 * glare, unfold) * scale;
        armTx = lerp(0.45, 2.6 + 0.25 * glare, unfold) * scale;
        armTy = lerp(0.05, 1.38 + 0.12 * glare, unfold) * scale;
        cos = Math.cos(flap);
        sin = Math.sin(flap);
        sweep = Math.sin(flap) * 0.35;
        int tint = Color.lerp(CREAM, WHITE, glare);
        float shine = 0.22f + 0.78f * glare * glare;
        for (side = -1; side <= 1; side += 2) {
            for (Row row : ROWS) row(solid, glow, camera, row, seconds, unfold, glare, alpha, tint, shine);
            edgeGlow(glow, camera, alpha, glare);
        }
    }

    private void row(FxMesh solid, FxMesh glow, Vec3 camera, Row row, float seconds, float unfold, float glare, float alpha, int tint, float shine) {
        for (int i = 0; i < row.count; i++) {
            double u = row.count == 1 ? 0 : i / (double) (row.count - 1);
            double t = lerp(row.from, row.to, u);
            int seed = row.seed * 31 + i * 7 + (side > 0 ? 1000 : 0);
            double jitter = hash(seed) - 0.5;
            double flutter = Math.sin(seconds * (5.5 + 2 * hash(seed + 3)) + i * 0.7) * (0.012 + 0.03 * glare);
            double spread = Math.toRadians(lerp(row.angleIn, row.angleOut, Math.pow(u, 1.2)));
            double angle = lerp(Math.toRadians(-95), spread, unfold) + Math.toRadians(jitter * 4) + flutter;
            double length = (lerp(row.lengthIn, row.lengthOut, u) + row.bulge * Math.sin(Math.PI * u * 0.85)) * (1 + jitter * 0.1) * (0.6 + 0.4 * unfold) * (1 + 0.08 * glare) * scale;
            double width = lerp(row.widthIn, row.widthOut, u) * (0.7 + 0.3 * unfold) * scale;
            double baseX = bezier(armSx, armCx, armTx, t);
            double baseY = bezier(armSy, armCy, armTy, t) - row.drop * scale;
            length = reach(baseX, baseY, angle, length);
            if (length < 0.2 * scale) continue;
            feather(solid, baseX, baseY, angle, length, width, -row.layer * scale, seed, tint, shine, alpha);
            if (row.layer < 0.05) featherGlow(glow, camera, baseX, baseY, angle, length, width, alpha, glare);
        }
    }

    private void feather(FxMesh mesh, double baseX, double baseY, double angle, double length, double width, double layer, int seed, int tint, float shine, float alpha) {
        double dx = Math.cos(angle), dy = Math.sin(angle);
        double sx = -dy, sy = dx;
        double[] d = direction(dx, dy, 0.18 + 0.05 * hash(seed + 9));
        double[] s = direction(sx, sy, 0);
        double[] n = cross(s, d);
        if (n[0] * frame[6] + n[1] * frame[7] + n[2] * frame[8] > 0) {
            n[0] = -n[0];
            n[1] = -n[1];
            n[2] = -n[2];
        }
        double[] origin = point(baseX, baseY, layer);
        double bend = (0.06 + 0.05 * hash(seed + 5)) * length;
        double cup = 0.16 * width;
        mesh.style(FxMesh.FEATHER, seed, Color.withAlpha(tint, alpha), shine);
        for (int row = 0; row < ROWS_ALONG - 1; row++) {
            double y0 = row / (double) (ROWS_ALONG - 1);
            double y1 = (row + 1) / (double) (ROWS_ALONG - 1);
            for (int column = 0; column < 2; column++) {
                double x0 = column - 1;
                double x1 = column;
                surface(mesh, origin, d, s, n, length, width, bend, cup, x0, y0);
                surface(mesh, origin, d, s, n, length, width, bend, cup, x1, y0);
                surface(mesh, origin, d, s, n, length, width, bend, cup, x1, y1);
                surface(mesh, origin, d, s, n, length, width, bend, cup, x0, y1);
            }
        }
    }

    private static void surface(FxMesh mesh, double[] o, double[] d, double[] s, double[] n, double length, double width, double bend, double cup, double x, double y) {
        double half = width * 0.5;
        double lift = cup * (1 - x * x) - bend * y * y;
        double px = o[0] + d[0] * length * y + s[0] * half * x + n[0] * lift;
        double py = o[1] + d[1] * length * y + s[1] * half * x + n[1] * lift;
        double pz = o[2] + d[2] * length * y + s[2] * half * x + n[2] * lift;
        double ax = s[0] * half - n[0] * 2 * x * cup, ay = s[1] * half - n[1] * 2 * x * cup, az = s[2] * half - n[2] * 2 * x * cup;
        double bx = d[0] * length - n[0] * 2 * y * bend, by = d[1] * length - n[1] * 2 * y * bend, bz = d[2] * length - n[2] * 2 * y * bend;
        double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        double inv = 1 / Math.max(1.0e-9, Math.sqrt(nx * nx + ny * ny + nz * nz));
        mesh.vertex(px, py, pz, (float) x, (float) y, nx * inv, ny * inv, nz * inv);
    }

    private void featherGlow(FxMesh glow, Vec3 camera, double baseX, double baseY, double angle, double length, double width, float alpha, float glare) {
        double[] from = point(baseX, baseY, 0.05 * scale);
        double[] to = point(baseX + Math.cos(angle) * length * 0.95, baseY + Math.sin(angle) * length * 0.95, 0.05 * scale + 0.15 * length);
        glow.style(FxMesh.BEAM, 7, Color.withAlpha(WARM, alpha * (0.1f + 0.3f * glare)), 0.65f);
        glow.streak(camera, new Vec3(from[0], from[1], from[2]), new Vec3(to[0], to[1], to[2]), width * (1.5 + glare));
    }

    private void edgeGlow(FxMesh glow, Vec3 camera, float alpha, float glare) {
        glow.style(FxMesh.BEAM, 3, Color.withAlpha(WHITE, alpha * (0.32f + 0.4f * glare)), 0);
        double[] previous = null;
        for (int i = 0; i <= 10; i++) {
            double t = i / 10.0;
            double[] p = point(bezier(armSx, armCx, armTx, t), bezier(armSy, armCy, armTy, t), -0.16 * scale);
            if (previous != null) {
                glow.streak(camera, new Vec3(previous[0], previous[1], previous[2]), new Vec3(p[0], p[1], p[2]), 0.3 * scale * (1 - 0.6 * t) * (1 + glare));
            }
            previous = p;
        }
        double[] middle = point(1.3 * scale, 0.25 * scale, 0.1 * scale);
        glow.style(FxMesh.SHELL, 5, Color.withAlpha(WARM, alpha * (0.1f + 0.3f * glare)), 0);
        glow.sphere(new Vec3(middle[0], middle[1], middle[2]), 1.5 * scale * (1 + 0.6 * glare), 8, 14);
    }

    private double reach(double baseX, double baseY, double angle, double length) {
        double[] origin = point(baseX, baseY, 0);
        double[] direction = direction(Math.cos(angle), Math.sin(angle), 0.2);
        if (direction[1] >= 0) return length;
        double room = (origin[1] - floor) / -direction[1];
        return Math.min(length, room * 0.97);
    }

    private double[] point(double x, double y, double depth) {
        double rx = x * cos - y * sin;
        double ry = x * sin + y * cos;
        double z = depth + 0.1 * scale + 0.04 * rx * rx / scale + sweep * rx;
        return new double[] {
            frame[0] + frame[3] * side * rx + frame[6] * z,
            frame[1] + ry + frame[7] * z,
            frame[2] + frame[5] * side * rx + frame[8] * z
        };
    }

    private double[] direction(double x, double y, double backward) {
        double rx = x * cos - y * sin;
        double ry = x * sin + y * cos;
        double vx = frame[3] * side * rx + frame[6] * backward;
        double vy = ry + frame[7] * backward;
        double vz = frame[5] * side * rx + frame[8] * backward;
        double inv = 1 / Math.sqrt(vx * vx + vy * vy + vz * vz);
        return new double[] { vx * inv, vy * inv, vz * inv };
    }

    private static double[] cross(double[] a, double[] b) {
        double x = a[1] * b[2] - a[2] * b[1];
        double y = a[2] * b[0] - a[0] * b[2];
        double z = a[0] * b[1] - a[1] * b[0];
        double inv = 1 / Math.max(1.0e-9, Math.sqrt(x * x + y * y + z * z));
        return new double[] { x * inv, y * inv, z * inv };
    }

    static double hash(int n) {
        double x = Math.sin(n * 127.1 + 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    static double bezier(double a, double b, double c, double t) {
        double u = 1 - t;
        return u * u * a + 2 * u * t * b + t * t * c;
    }

    static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
