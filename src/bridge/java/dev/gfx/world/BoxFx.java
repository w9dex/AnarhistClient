package dev.gfx.world;

import dev.lib.Color;

public final class BoxFx {
    public static final int ALL_FACES = 0b111111;
    public static final int ALL_EDGES = 0xFFF;

    private BoxFx() {
    }

    public static void line(World3D.Mesh mesh, double camX, double camY, double camZ,
                            double ax, double ay, double az, double bx, double by, double bz,
                            double width, int colorA, int colorB) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double tx = camX - (ax + bx) * 0.5, ty = camY - (ay + by) * 0.5, tz = camZ - (az + bz) * 0.5;
        double sx = dy * tz - dz * ty;
        double sy = dz * tx - dx * tz;
        double sz = dx * ty - dy * tx;
        double length = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (length < 1.0e-9) return;
        double scale = width / 2 * 1.25 / length;
        double ox = sx * scale, oy = sy * scale, oz = sz * scale;
        double ix = ox * 0.45, iy = oy * 0.45, iz = oz * 0.45;
        int clearA = Color.withAlpha(colorA, 0);
        int clearB = Color.withAlpha(colorB, 0);
        mesh.quad(ax - ix, ay - iy, az - iz, colorA, bx - ix, by - iy, bz - iz, colorB,
            bx + ix, by + iy, bz + iz, colorB, ax + ix, ay + iy, az + iz, colorA);
        mesh.quad(ax + ix, ay + iy, az + iz, colorA, bx + ix, by + iy, bz + iz, colorB,
            bx + ox, by + oy, bz + oz, clearB, ax + ox, ay + oy, az + oz, clearA);
        mesh.quad(ax - ox, ay - oy, az - oz, clearA, bx - ox, by - oy, bz - oz, clearB,
            bx - ix, by - iy, bz - iz, colorB, ax - ix, ay - iy, az - iz, colorA);
    }

    public static void faces(World3D.Mesh mesh, double x0, double y0, double z0, double x1, double y1, double z1, int mask, int color) {
        if ((mask & 1) != 0) mesh.quad(x0, y0, z0, color, x1, y0, z0, color, x1, y0, z1, color, x0, y0, z1, color);
        if ((mask & 2) != 0) mesh.quad(x0, y1, z0, color, x0, y1, z1, color, x1, y1, z1, color, x1, y1, z0, color);
        if ((mask & 4) != 0) mesh.quad(x0, y0, z0, color, x0, y1, z0, color, x1, y1, z0, color, x1, y0, z0, color);
        if ((mask & 8) != 0) mesh.quad(x0, y0, z1, color, x1, y0, z1, color, x1, y1, z1, color, x0, y1, z1, color);
        if ((mask & 16) != 0) mesh.quad(x0, y0, z0, color, x0, y0, z1, color, x0, y1, z1, color, x0, y1, z0, color);
        if ((mask & 32) != 0) mesh.quad(x1, y0, z0, color, x1, y1, z0, color, x1, y1, z1, color, x1, y0, z1, color);
    }

    public static void edges(World3D.Mesh mesh, double camX, double camY, double camZ,
                             double x0, double y0, double z0, double x1, double y1, double z1, int mask,
                             double width, int glow, int core) {
        for (int i = 0; i < 12; i++) {
            if ((mask & (1 << i)) == 0) continue;
            int a = i & 1, b = (i >> 1) & 1;
            double ax, ay, az, bx, by, bz;
            if (i < 4) {
                ay = by = a == 0 ? y0 : y1;
                az = bz = b == 0 ? z0 : z1;
                ax = x0;
                bx = x1;
            } else if (i < 8) {
                ax = bx = a == 0 ? x0 : x1;
                az = bz = b == 0 ? z0 : z1;
                ay = y0;
                by = y1;
            } else {
                ax = bx = a == 0 ? x0 : x1;
                ay = by = b == 0 ? y0 : y1;
                az = z0;
                bz = z1;
            }
            if (Color.alpha(glow) > 0) line(mesh, camX, camY, camZ, ax, ay, az, bx, by, bz, width * 3.5, glow, glow);
            line(mesh, camX, camY, camZ, ax, ay, az, bx, by, bz, width, core, core);
        }
    }

    public static float distanceFade(double distanceSqr, double range) {
        double distance = Math.sqrt(distanceSqr);
        double t = (distance - range * 0.75) / (range * 0.25);
        if (t <= 0) return 1;
        if (t >= 1) return 0;
        t = 1 - t;
        return (float) (t * t * (3 - 2 * t));
    }
}
