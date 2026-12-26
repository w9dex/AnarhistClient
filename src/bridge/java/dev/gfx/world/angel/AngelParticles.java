package dev.gfx.world.angel;

import dev.lib.Color;
import net.minecraft.world.phys.Vec3;

import java.util.SplittableRandom;

final class AngelParticles {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int SPARK = 0xFFFFD27C;
    private static final int WARM = 0xFFFFF0D4;
    private static final int PALE = 0xFFFFF8E8;
    private static final int MOTES = 56;
    private static final int SPARKS = 240;
    private static final int WISPS = 34;
    private static final int SPIRALS = 16;
    private static final int FEATHERS = 22;
    private static final int WISP_POINTS = 18;
    private static final int COIL_POINTS = 30;
    private static final int STAR = 0;
    private static final int GLOBE = 1;
    private static final int GEM = 2;
    private static final double FAR = 18;

    private final float[][] motes = new float[MOTES][8];
    private final float[][] sparks = new float[SPARKS][15];
    private final float[][] wisps = new float[WISPS][9];
    private final float[][] spirals = new float[SPIRALS][10];
    private final float[][] feathers = new float[FEATHERS][12];
    private final Vec3[] wispPath = new Vec3[WISP_POINTS];
    private final double[] wispThickness = new double[WISP_POINTS];
    private final Vec3[] coilPath = new Vec3[COIL_POINTS];
    private final double[] coilThickness = new double[COIL_POINTS];
    private final double height;
    private final double scale;

    AngelParticles(double height, double scale, float burst) {
        this.height = height;
        this.scale = scale;
        SplittableRandom random = new SplittableRandom(System.nanoTime());
        for (float[] m : motes) {
            double angle = random.nextDouble(Math.PI * 2);
            double radius = random.nextDouble(0.5, 2.6) * scale;
            m[0] = (float) (Math.cos(angle) * radius);
            m[1] = (float) random.nextDouble(0.15, height + 1.8);
            m[2] = (float) (Math.sin(angle) * radius * 0.5);
            m[3] = (float) random.nextDouble(0.12, 0.45);
            m[4] = (float) random.nextDouble(Math.PI * 2);
            m[5] = (float) random.nextDouble(0.03, 0.07);
            m[6] = random.nextDouble() < 0.3 ? STAR : GLOBE;
            m[7] = (float) random.nextDouble(0.6, 2.4);
        }
        for (float[] p : sparks) {
            boolean column = random.nextDouble() < 0.28;
            double angle = random.nextDouble(Math.PI * 2);
            double radius = column ? random.nextDouble(0.3) : Math.sqrt(random.nextDouble()) * scale;
            p[0] = (float) (Math.cos(angle) * radius);
            p[1] = (float) (column ? random.nextDouble(0.1, 0.3) : random.nextDouble(0.15, height * 1.2 + 0.8));
            p[2] = (float) (Math.sin(angle) * radius);
            p[3] = (float) (burst + random.nextDouble(column ? 0.2 : 0, column ? 1.8 : 1.2));
            p[4] = (float) (column ? random.nextDouble(1.0, 2.4) : random.nextDouble(0.15, 0.9));
            p[5] = (float) random.nextDouble(1.3, 2.8);
            p[6] = (float) random.nextDouble(0.05, 0.14);
            p[7] = (float) random.nextDouble(Math.PI * 2);
            double roll = random.nextDouble();
            p[8] = roll < 0.42 ? STAR : roll < 0.78 ? GLOBE : GEM;
            p[9] = (float) random.nextDouble();
            p[10] = (float) random.nextDouble(-0.6, 0.6);
            p[11] = (float) random.nextDouble(-3, 3);
            p[12] = (float) random.nextDouble(-2.5, 2.5);
            p[13] = (float) random.nextDouble(-2, 2);
            p[14] = (float) random.nextDouble(Math.PI * 2);
        }
        for (float[] w : wisps) {
            w[0] = (float) random.nextDouble(Math.PI * 2);
            w[1] = (float) (random.nextDouble(0.2, 0.9) * scale);
            w[2] = (float) random.nextDouble(0.15, height * 0.9);
            w[3] = (float) (burst - 0.1 + random.nextDouble(1.1));
            w[4] = (float) random.nextDouble(1.6, 2.7);
            w[5] = (float) random.nextDouble(0.7, 1.6) * (random.nextBoolean() ? 1 : -1);
            w[6] = (float) random.nextDouble(0.5, 1.4);
            w[7] = (float) (random.nextDouble(0.03, 0.07) * scale);
            w[8] = (float) random.nextDouble(100);
        }
        for (float[] s : spirals) {
            double angle = random.nextDouble(Math.PI * 2);
            double radius = random.nextDouble(0.3, 1.4) * scale;
            s[0] = (float) (Math.cos(angle) * radius);
            s[1] = (float) random.nextDouble(0.3, height + 0.9);
            s[2] = (float) (Math.sin(angle) * radius);
            s[3] = (float) (burst + 0.05 + random.nextDouble(1.0));
            s[4] = (float) random.nextDouble(1.5, 2.6);
            s[5] = (float) (random.nextDouble(0.12, 0.26) * scale);
            s[6] = (float) random.nextDouble(0.2, 0.6);
            s[7] = (float) random.nextDouble(Math.PI * 2);
            s[8] = (float) random.nextDouble(-1.5, 1.5);
            s[9] = random.nextBoolean() ? 1 : -1;
        }
        for (float[] f : feathers) {
            int side = random.nextBoolean() ? 1 : -1;
            f[0] = (float) (side * random.nextDouble(0.4, 2.6) * scale);
            f[1] = (float) (height * 0.7 + random.nextDouble(-0.6, 1.3) * scale);
            f[2] = (float) random.nextDouble(-0.2, 0.4);
            f[3] = (float) (burst - 0.55 + random.nextDouble(0.65));
            f[4] = (float) random.nextDouble(0.25, 0.55);
            f[5] = (float) random.nextDouble(Math.PI * 2);
            f[6] = (float) random.nextDouble(1.2, 2.6);
            f[7] = (float) random.nextDouble(Math.PI * 2);
            f[8] = (float) random.nextDouble(1.5, 3.5);
            f[9] = (float) (random.nextDouble(0.3, 0.5) * scale);
            f[10] = (float) (side * random.nextDouble(0.1, 0.5));
            f[11] = (float) random.nextDouble(1000);
        }
    }

    void motes(FxMesh glow, Vec3 camera, Vec3 feet, Vec3 right, Vec3 back, float seconds, float alpha) {
        if (alpha <= 0.01f) return;
        double top = height + 1.8;
        for (int i = 0; i < MOTES; i++) {
            float[] m = motes[i];
            double y = 0.15 + (m[1] + seconds * m[3]) % (top - 0.15);
            double sway = Math.sin(seconds * 1.3 + m[4]) * 0.14;
            Vec3 at = feet.add(right.scale(m[0] + sway)).add(back.scale(m[2] - 0.2)).add(0, y, 0);
            float edge = (float) Math.max(0, Math.min(1, Math.min((y - 0.15) / 0.5, (top - y) / 0.5)));
            float twinkle = 0.45f + 0.55f * (float) Math.abs(Math.sin(seconds * 3.2 + m[4] * 3));
            int color = Color.withAlpha(Color.lerp(SPARK, WHITE, twinkle * 0.5f), alpha * edge * twinkle);
            double size = m[5] * scale;
            Vec3[] axes = FxMesh.tumble(m[4] + seconds * m[7], m[4] * 2 + seconds * m[7] * 0.7, seconds * m[7] * 0.4);
            boolean far = camera.distanceTo(at) > FAR;
            if (m[6] == STAR) star(glow, at, axes, size * 1.3, color, 300 + i, far);
            else globe(glow, at, size, color, 300 + i, far);
        }
    }

    void burst(FxMesh solid, FxMesh glow, Vec3 camera, Vec3 ground, Vec3 right, Vec3 back, float seconds) {
        sparks(glow, camera, ground, seconds);
        wisps(glow, ground, seconds);
        spirals(glow, ground, seconds);
        feathers(solid, glow, ground, right, back, seconds);
    }

    private void sparks(FxMesh glow, Vec3 camera, Vec3 ground, float seconds) {
        for (int i = 0; i < SPARKS; i++) {
            float[] p = sparks[i];
            float age = seconds - p[3];
            if (age < 0 || age > p[5]) continue;
            float life = age / p[5];
            float alpha = Math.min(1, age / 0.12f) * (1 - life * life);
            double swirl = age * p[10];
            double cs = Math.cos(swirl), sn = Math.sin(swirl);
            double x = p[0] * cs - p[2] * sn + Math.sin(age * 2.1 + p[7]) * 0.16;
            double z = p[0] * sn + p[2] * cs + Math.cos(age * 1.7 + p[7]) * 0.12;
            Vec3 at = ground.add(x, p[1] + age * p[4] + age * age * 0.08, z);
            int color = Color.withAlpha(Color.lerp(SPARK, WHITE, p[9] * 0.65f), alpha);
            double size = p[6] * scale * (1 - 0.3 * life);
            Vec3[] axes = FxMesh.tumble(p[14] + age * p[11], p[7] + age * p[12], p[14] * 0.5 + age * p[13]);
            boolean far = camera.distanceTo(at) > FAR;
            int seed = 500 + i;
            if (p[8] == STAR) star(glow, at, axes, size * 1.6, color, seed, far);
            else if (p[8] == GLOBE) globe(glow, at, size * 0.8, color, seed, far);
            else gem(glow, at, axes, size, color, seed);
        }
    }

    private static void star(FxMesh glow, Vec3 at, Vec3[] axes, double size, int color, int seed, boolean far) {
        glow.style(FxMesh.TUBE, seed, color, 0.55f);
        glow.sparkle(at, axes[0], axes[1], axes[2], size * 1.7, size * 0.16);
        glow.style(FxMesh.SHELL, seed, Color.withAlpha(WHITE, Color.alpha(color) / 255f), 0.75f);
        glow.sphere(at, size * 0.28, far ? 3 : 4, far ? 5 : 7);
    }

    private static void globe(FxMesh glow, Vec3 at, double size, int color, int seed, boolean far) {
        glow.style(FxMesh.SHELL, seed, color, 0.6f);
        glow.sphere(at, size * 0.55, far ? 3 : 5, far ? 6 : 9);
        glow.style(FxMesh.SHELL, seed + 1, Color.multiplyAlpha(color, 0.3f), 0);
        glow.sphere(at, size * 1.3, far ? 3 : 4, far ? 6 : 8);
    }

    private static void gem(FxMesh glow, Vec3 at, Vec3[] axes, double size, int color, int seed) {
        glow.style(FxMesh.CRYSTAL, seed, color, 0);
        glow.crystal(at, axes[0], axes[1], axes[2], size * 0.55, 1.75);
    }

    private void wisps(FxMesh glow, Vec3 ground, float seconds) {
        for (int i = 0; i < WISPS; i++) {
            float[] w = wisps[i];
            float age = seconds - w[3];
            if (age < 0 || age > w[4]) continue;
            float life = age / w[4];
            float alpha = Math.min(1, age / 0.25f) * (1 - life) * (1 - life);
            for (int j = 0; j < WISP_POINTS; j++) {
                double along = j / (double) (WISP_POINTS - 1);
                double angle = w[0] + w[5] * (age * 1.6 + along * 2.4);
                double radius = w[1] * (1 + along * 0.5 + age * 0.25);
                double y = w[2] + age * w[6] + along * 1.4 * scale;
                double wobble = Math.sin(along * 7 + age * 3 + w[8]) * 0.1 * scale;
                double lean = Math.cos(along * 5 + age * 2.2 + w[8]) * 0.08 * scale;
                wispPath[j] = ground.add(Math.cos(angle) * (radius + wobble), y + lean, Math.sin(angle) * (radius + wobble));
                wispThickness[j] = Math.sin(Math.PI * (0.05 + 0.9 * along)) * (0.65 + 0.35 * Math.sin(along * 11 + age * 5 + w[8]));
            }
            glow.style(FxMesh.TUBE, 700 + i, Color.withAlpha(Color.lerp(SPARK, PALE, 0.4f + 0.4f * (float) AngelWings.hash(i)), alpha * 0.85f), 0.25f);
            glow.path(wispPath, w[7] * (1 + life), wispThickness, 6);
        }
    }

    private void spirals(FxMesh glow, Vec3 ground, float seconds) {
        for (int i = 0; i < SPIRALS; i++) {
            float[] s = spirals[i];
            float age = seconds - s[3];
            if (age < 0 || age > s[4]) continue;
            float life = age / s[4];
            float alpha = Math.min(1, age / 0.2f) * (1 - life * life);
            Vec3 center = ground.add(s[0] * (1 + age * 0.3), s[1] + age * s[6], s[2] * (1 + age * 0.3));
            Vec3[] axes = FxMesh.tumble(s[7] + age * s[8], s[7] * 1.3 + age * 0.9, age * s[8] * 0.6);
            double size = s[5] * (0.6 + 0.6 * life);
            for (int j = 0; j < COIL_POINTS; j++) {
                double along = j / (double) (COIL_POINTS - 1);
                double angle = s[9] * (along * Math.PI * 5 + age * 6);
                double radius = size * (0.15 + 0.85 * along);
                coilPath[j] = center.add(axes[0].scale(Math.cos(angle) * radius)).add(axes[2].scale(Math.sin(angle) * radius)).add(axes[1].scale((along - 0.5) * size * 1.4));
                coilThickness[j] = 0.3 + 0.7 * Math.sin(Math.PI * along);
            }
            glow.style(FxMesh.TUBE, 900 + i, Color.withAlpha(Color.lerp(SPARK, WARM, 0.5f), alpha), 0.6f);
            glow.path(coilPath, 0.016 * scale, coilThickness, 5);
            glow.style(FxMesh.SHELL, 950 + i, Color.withAlpha(WHITE, alpha), 0.8f);
            glow.sphere(center, size * 0.12, 3, 6);
        }
    }

    private void feathers(FxMesh solid, FxMesh glow, Vec3 ground, Vec3 right, Vec3 back, float seconds) {
        for (int i = 0; i < FEATHERS; i++) {
            float[] f = feathers[i];
            float age = seconds - f[3];
            if (age < 0) continue;
            float life = age / 3.4f;
            if (life >= 1) continue;
            float alpha = Math.min(1, age / 0.2f) * (1 - life * life * life);
            double length = f[9];
            double landing = (f[1] - length * 0.2) / f[4];
            float drift = (float) Math.min(age, landing);
            float settle = (float) Math.max(0, Math.min(1, (age - landing) / 0.35));
            double sway = Math.sin(drift * f[6] + f[5]) * 0.45 * scale * (1 - settle);
            Vec3 at = ground.add(right.scale(f[0] + f[10] * drift * 1.6 + sway)).add(back.scale(f[2] + Math.cos(drift * f[6] * 0.8 + f[5]) * 0.3))
                .add(0, Math.max(length * 0.2 * (1 - settle) + 0.04, f[1] - drift * f[4]), 0);
            double spin = drift * f[8] + f[7];
            double rock = Math.sin(drift * f[6] + f[5]) * 0.9 * (1 - settle);
            Vec3 hanging = new Vec3(Math.cos(spin) * Math.sin(rock), -Math.cos(rock), Math.sin(spin) * Math.sin(rock));
            Vec3 lying = new Vec3(Math.cos(spin), 0, Math.sin(spin));
            Vec3 direction = hanging.scale(1 - settle).add(lying.scale(settle)).normalize();
            Vec3 helper = settle > 0.5 ? new Vec3(0, 1, 0) : new Vec3(Math.cos(spin * 0.7), 0.15, Math.sin(spin * 0.7));
            Vec3 side = direction.cross(helper).normalize();
            Vec3 normal = side.cross(direction).normalize();
            Vec3 base = at.subtract(direction.scale(length * 0.5));
            solid.style(FxMesh.FEATHER, 1100 + i, Color.withAlpha(PALE, alpha), 0.35f + 0.4f * (1 - life));
            for (int column = 0; column < 2; column++) {
                for (int row = 0; row < 3; row++) {
                    double y0 = row / 3.0, y1 = (row + 1) / 3.0;
                    corner(solid, base, direction, side, normal, length, column - 1, y0);
                    corner(solid, base, direction, side, normal, length, column, y0);
                    corner(solid, base, direction, side, normal, length, column, y1);
                    corner(solid, base, direction, side, normal, length, column - 1, y1);
                }
            }
            glow.style(FxMesh.SHELL, 1200 + i, Color.withAlpha(WARM, alpha * 0.25f), 0);
            glow.sphere(at, length * 0.55, 4, 8);
        }
    }

    private static void corner(FxMesh mesh, Vec3 base, Vec3 direction, Vec3 side, Vec3 normal, double length, double x, double y) {
        double width = length * 0.36;
        double curl = 0.08 * length * (1 - x * x) - 0.06 * length * y * y;
        Vec3 p = base.add(direction.scale(length * y)).add(side.scale(width * 0.5 * x)).add(normal.scale(curl));
        Vec3 bent = normal.add(side.scale(0.3 * x)).add(direction.scale(0.2 * y)).normalize();
        mesh.vertex(p, (float) x, (float) y, bent);
    }

    void column(FxMesh glow, Vec3 ground, float k) {
        if (k <= 0 || k >= 1) return;
        float grow = AngelLight.ease(Math.min(1, k * 3));
        float fade = k < 0.4f ? 1 : 1 - AngelLight.ease((k - 0.4f) / 0.6f);
        AngelLight.pillar(glow, ground, ground.add(0, 5.5 * scale * grow, 0), 0.55 * scale, Color.withAlpha(SPARK, 0.5f * fade), Color.withAlpha(WHITE, 0.85f * fade));
    }
}
