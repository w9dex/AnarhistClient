package dev.gfx.world.angel;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.gfx.world.World3D;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

public final class FxMesh {
    public static final int FEATHER = 0;
    public static final int BEAM = 1;
    public static final int HALO = 2;
    public static final int SHELL = 3;
    public static final int SIGIL = 4;
    public static final int TUBE = 5;
    public static final int CRYSTAL = 6;

    private static final int FLOATS = 8;
    private static final int INTS = 4;

    private final RenderType type;
    private float[] floats = new float[FLOATS * 4096];
    private int[] ints = new int[INTS * 4096];
    private int vertices;
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private int time;
    private int color;
    private int kindSeed;
    private int param;
    private double floor = Double.NEGATIVE_INFINITY;

    public FxMesh(String name, RenderPipeline pipeline, boolean sorted) {
        RenderSetup.RenderSetupBuilder setup = RenderSetup.builder(pipeline);
        if (sorted) setup = setup.sortOnUpload();
        type = RenderType.create(name, setup.createRenderSetup());
    }

    public FxMesh begin(Vec3 camera) {
        vertices = 0;
        floor = Double.NEGATIVE_INFINITY;
        cameraX = camera.x;
        cameraY = camera.y;
        cameraZ = camera.z;
        return this;
    }

    public FxMesh floor(double y) {
        floor = y;
        return this;
    }

    public FxMesh time(float seconds) {
        time = Math.clamp(Math.round(seconds * 100), 0, 32767);
        return this;
    }

    public FxMesh style(int kind, int seed, int argb, float amount) {
        kindSeed = kind << 16 | (seed & 0x7FFF);
        color = argb;
        param = Math.clamp(Math.round(amount * 1000), 0, 32767);
        return this;
    }

    public void vertex(double x, double y, double z, float u, float v, double nx, double ny, double nz) {
        if ((vertices + 1) * FLOATS > floats.length) {
            floats = Arrays.copyOf(floats, floats.length * 2);
            ints = Arrays.copyOf(ints, ints.length * 2);
        }
        int f = vertices * FLOATS;
        floats[f] = (float) (x - cameraX);
        floats[f + 1] = (float) (Math.max(y, floor) - cameraY);
        floats[f + 2] = (float) (z - cameraZ);
        floats[f + 3] = u;
        floats[f + 4] = v;
        floats[f + 5] = (float) nx;
        floats[f + 6] = (float) ny;
        floats[f + 7] = (float) nz;
        int i = vertices * INTS;
        ints[i] = color;
        ints[i + 1] = kindSeed;
        ints[i + 2] = time;
        ints[i + 3] = param;
        vertices++;
    }

    public void vertex(Vec3 p, float u, float v, Vec3 n) {
        vertex(p.x, p.y, p.z, u, v, n.x, n.y, n.z);
    }

    public void sprite(Vec3 center, Vec3 right, Vec3 up, double size, Vec3 normal) {
        double rx = right.x * size, ry = right.y * size, rz = right.z * size;
        double ux = up.x * size, uy = up.y * size, uz = up.z * size;
        vertex(center.x - rx - ux, center.y - ry - uy, center.z - rz - uz, -1, -1, normal.x, normal.y, normal.z);
        vertex(center.x + rx - ux, center.y + ry - uy, center.z + rz - uz, 1, -1, normal.x, normal.y, normal.z);
        vertex(center.x + rx + ux, center.y + ry + uy, center.z + rz + uz, 1, 1, normal.x, normal.y, normal.z);
        vertex(center.x - rx + ux, center.y - ry + uy, center.z - rz + uz, -1, 1, normal.x, normal.y, normal.z);
    }

    public void streak(Vec3 camera, Vec3 from, Vec3 to, double width) {
        Vec3 direction = to.subtract(from);
        if (direction.lengthSqr() < 1.0e-10) return;
        Vec3 toCamera = camera.subtract(from.add(to).scale(0.5));
        Vec3 side = direction.cross(toCamera);
        if (side.lengthSqr() < 1.0e-10) return;
        side = side.normalize().scale(width / 2);
        Vec3 normal = toCamera.normalize();
        vertex(from.subtract(side), -1, 0, normal);
        vertex(from.add(side), 1, 0, normal);
        vertex(to.add(side), 1, 1, normal);
        vertex(to.subtract(side), -1, 1, normal);
    }

    public void tube(Vec3 from, Vec3 to, double startRadius, double endRadius, int sides, int rings) {
        Vec3 axis = to.subtract(from);
        double length = axis.length();
        if (length < 1.0e-6) return;
        Vec3 direction = axis.scale(1 / length);
        Vec3 helper = Math.abs(direction.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 a = direction.cross(helper).normalize();
        Vec3 b = direction.cross(a);
        for (int i = 0; i < rings; i++) {
            for (int j = 0; j < sides; j++) {
                tubeVertex(from, direction, a, b, length, startRadius, endRadius, i, j, rings, sides);
                tubeVertex(from, direction, a, b, length, startRadius, endRadius, i, j + 1, rings, sides);
                tubeVertex(from, direction, a, b, length, startRadius, endRadius, i + 1, j + 1, rings, sides);
                tubeVertex(from, direction, a, b, length, startRadius, endRadius, i + 1, j, rings, sides);
            }
        }
    }

    private void tubeVertex(Vec3 from, Vec3 direction, Vec3 a, Vec3 b, double length, double startRadius, double endRadius, int ring, int side, int rings, int sides) {
        double along = ring / (double) rings;
        double angle = Math.PI * 2 * side / sides;
        double radius = startRadius + (endRadius - startRadius) * along;
        double c = Math.cos(angle), s = Math.sin(angle);
        double nx = a.x * c + b.x * s, ny = a.y * c + b.y * s, nz = a.z * c + b.z * s;
        vertex(from.x + direction.x * length * along + nx * radius, from.y + direction.y * length * along + ny * radius, from.z + direction.z * length * along + nz * radius,
            (float) side / sides, (float) along, nx, ny, nz);
    }

    public void sphere(Vec3 center, double radius, int rings, int slices) {
        for (int i = 0; i < rings; i++) {
            for (int j = 0; j < slices; j++) {
                sphereVertex(center, radius, i, j, rings, slices);
                sphereVertex(center, radius, i + 1, j, rings, slices);
                sphereVertex(center, radius, i + 1, j + 1, rings, slices);
                sphereVertex(center, radius, i, j + 1, rings, slices);
            }
        }
    }

    private void sphereVertex(Vec3 c, double radius, int ring, int slice, int rings, int slices) {
        double lat = Math.PI * ring / rings - Math.PI / 2;
        double lon = Math.PI * 2 * slice / slices;
        double nx = Math.cos(lat) * Math.cos(lon), ny = Math.sin(lat), nz = Math.cos(lat) * Math.sin(lon);
        vertex(c.x + nx * radius, c.y + ny * radius, c.z + nz * radius, (float) slice / slices, (float) ring / rings, nx, ny, nz);
    }

    public void torus(Vec3 center, Vec3 a, Vec3 b, Vec3 axis, double major, double minor, int around, int tube) {
        for (int i = 0; i < around; i++) {
            for (int j = 0; j < tube; j++) {
                torusVertex(center, a, b, axis, major, minor, i, j, around, tube);
                torusVertex(center, a, b, axis, major, minor, i + 1, j, around, tube);
                torusVertex(center, a, b, axis, major, minor, i + 1, j + 1, around, tube);
                torusVertex(center, a, b, axis, major, minor, i, j + 1, around, tube);
            }
        }
    }

    private void torusVertex(Vec3 c, Vec3 a, Vec3 b, Vec3 axis, double major, double minor, int i, int j, int around, int tube) {
        double phi = Math.PI * 2 * i / around;
        double theta = Math.PI * 2 * j / tube;
        double ox = a.x * Math.cos(phi) + b.x * Math.sin(phi);
        double oy = a.y * Math.cos(phi) + b.y * Math.sin(phi);
        double oz = a.z * Math.cos(phi) + b.z * Math.sin(phi);
        double nx = ox * Math.cos(theta) + axis.x * Math.sin(theta);
        double ny = oy * Math.cos(theta) + axis.y * Math.sin(theta);
        double nz = oz * Math.cos(theta) + axis.z * Math.sin(theta);
        vertex(c.x + ox * major + nx * minor, c.y + oy * major + ny * minor, c.z + oz * major + nz * minor, (float) i / around, (float) j / tube, nx, ny, nz);
    }

    public void path(Vec3[] points, double radius, double[] thickness, int sides) {
        int n = points.length;
        if (n < 2) return;
        Vec3 tangent = points[1].subtract(points[0]).normalize();
        Vec3 helper = Math.abs(tangent.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 a = tangent.cross(helper).normalize();
        Vec3[] ringA = new Vec3[n];
        Vec3[] ringB = new Vec3[n];
        for (int i = 0; i < n; i++) {
            Vec3 next = points[Math.min(n - 1, i + 1)].subtract(points[Math.max(0, i - 1)]);
            if (next.lengthSqr() > 1.0e-12) tangent = next.normalize();
            a = a.subtract(tangent.scale(a.dot(tangent)));
            a = a.lengthSqr() < 1.0e-10 ? tangent.cross(helper).normalize() : a.normalize();
            ringA[i] = a;
            ringB[i] = tangent.cross(a);
        }
        for (int i = 0; i < n - 1; i++) {
            for (int j = 0; j < sides; j++) {
                pathVertex(points, ringA, ringB, radius, thickness, i, j, n, sides);
                pathVertex(points, ringA, ringB, radius, thickness, i, j + 1, n, sides);
                pathVertex(points, ringA, ringB, radius, thickness, i + 1, j + 1, n, sides);
                pathVertex(points, ringA, ringB, radius, thickness, i + 1, j, n, sides);
            }
        }
    }

    private void pathVertex(Vec3[] points, Vec3[] ringA, Vec3[] ringB, double radius, double[] thickness, int i, int j, int n, int sides) {
        double angle = Math.PI * 2 * j / sides;
        double c = Math.cos(angle), s = Math.sin(angle);
        Vec3 a = ringA[i], b = ringB[i];
        double nx = a.x * c + b.x * s, ny = a.y * c + b.y * s, nz = a.z * c + b.z * s;
        double r = radius * thickness[i];
        Vec3 p = points[i];
        vertex(p.x + nx * r, p.y + ny * r, p.z + nz * r, (float) j / sides, i / (float) (n - 1), nx, ny, nz);
    }

    public void crystal(Vec3 center, Vec3 ax, Vec3 ay, Vec3 az, double size, double stretch) {
        Vec3 top = center.add(ay.scale(size * stretch));
        Vec3 bottom = center.subtract(ay.scale(size * stretch));
        Vec3[] belt = {
            center.add(ax.scale(size)), center.add(az.scale(size)), center.subtract(ax.scale(size)), center.subtract(az.scale(size))
        };
        for (int i = 0; i < 4; i++) {
            Vec3 p = belt[i];
            Vec3 q = belt[(i + 1) % 4];
            face(top, p, q);
            face(bottom, q, p);
        }
    }

    private void face(Vec3 apex, Vec3 p, Vec3 q) {
        Vec3 normal = p.subtract(apex).cross(q.subtract(apex)).normalize();
        vertex(apex, 0, 0, normal);
        vertex(p, 1, 0, normal);
        vertex(q, 0, 1, normal);
        vertex(q, 0, 1, normal);
    }

    public void sparkle(Vec3 center, Vec3 ax, Vec3 ay, Vec3 az, double length, double width) {
        Vec3[] directions = { ax, ax.scale(-1), ay, ay.scale(-1), az, az.scale(-1) };
        for (int i = 0; i < directions.length; i++) {
            double reach = length * (i < 2 ? 0.7 : i < 4 ? 1.0 : 0.55);
            tube(center, center.add(directions[i].scale(reach)), width, width * 0.05, 4, 1);
        }
    }

    public static Vec3[] tumble(double yaw, double pitch, double roll) {
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch), cr = Math.cos(roll), sr = Math.sin(roll);
        Vec3 x = new Vec3(cy * cr + sy * sp * sr, cp * sr, -sy * cr + cy * sp * sr);
        Vec3 y = new Vec3(-cy * sr + sy * sp * cr, cp * cr, sy * sr + cy * sp * cr);
        Vec3 z = new Vec3(sy * cp, -sp, cy * cp);
        return new Vec3[] { x, y, z };
    }

    public void submit(World3D world) {
        if (vertices == 0) return;
        int count = vertices;
        float[] f = Arrays.copyOf(floats, count * FLOATS);
        int[] d = Arrays.copyOf(ints, count * INTS);
        world.submitAfterTerrain(type, (pose, buffer) -> {
            for (int v = 0; v < count; v++) {
                int a = v * FLOATS;
                int b = v * INTS;
                buffer.addVertex(pose, f[a], f[a + 1], f[a + 2])
                    .setColor(d[b])
                    .setUv(f[a + 3], f[a + 4])
                    .setUv1(d[b + 1] >>> 16, d[b + 1] & 0x7FFF)
                    .setUv2(d[b + 2], d[b + 3])
                    .setNormal(f[a + 5], f[a + 6], f[a + 7]);
            }
        });
        vertices = 0;
    }
}
