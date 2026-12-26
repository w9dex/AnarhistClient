package dev.gfx.world.angel;

import dev.gfx.canvas.Pipelines;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.Projector;
import dev.gfx.world.StandIn;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;

public final class AngelAscension {
    public static final float LIFE = 6.8f;
    private static final float UNFURL = 0.9f;
    private static final float GLARE = 2.6f;
    private static final float PEAK = 3.25f;
    private static final float CROSS_END = 4.9f;
    private static final float SPARKS = 3.5f;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int WARM = 0xFFFFF1D6;
    private static final int GOLD = 0xFFFFC66A;

    private static final class Run {
        final Vec3 at;
        final double height;
        final double scale;
        final Entity victim;
        final PlayerSkin skin;
        final long start = System.currentTimeMillis();
        final AngelParticles particles;
        final float[] rayLengths = new float[AngelLight.RAYS];
        final Vec3[] rayDirections = new Vec3[AngelLight.RAYS];
        Entity carried;
        Vec3 crossRight;
        boolean released;

        Run(Vec3 at, double height, Entity victim) {
            this.at = at;
            this.height = height;
            this.scale = height / 1.8 * 1.15;
            this.victim = victim;
            this.skin = StandIn.skinOf(victim);
            this.particles = new AngelParticles(height, scale, SPARKS);
            SplittableRandom random = new SplittableRandom(System.nanoTime());
            for (int i = 0; i < AngelLight.RAYS; i++) {
                rayLengths[i] = (float) random.nextDouble(1.6, 3.9);
                double z = random.nextDouble(-1, 1);
                double angle = random.nextDouble(Math.PI * 2);
                double r = Math.sqrt(1 - z * z);
                rayDirections[i] = new Vec3(r * Math.cos(angle), z, r * Math.sin(angle));
            }
        }

        float seconds() {
            return (System.currentTimeMillis() - start) / 1000f;
        }

        Vec3 feet(float s) {
            double rise = 0.6 * AngelLight.ease(Math.min(1, s / 1.0f)) + Math.sin(s * 1.7) * 0.05;
            return at.add(0, rise, 0);
        }
    }

    private final List<Run> runs = new ArrayList<>();
    private final AngelWings wings = new AngelWings();
    private FxMesh solid;
    private FxMesh glow;

    public void start(Vec3 at, double height, Entity victim) {
        runs.add(new Run(at, height, victim));
    }

    public void clear() {
        for (Run run : runs) release(run);
        runs.clear();
    }

    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        for (Iterator<Run> it = runs.iterator(); it.hasNext(); ) {
            Run run = it.next();
            float s = run.seconds();
            if (s > LIFE || level == null) {
                release(run);
                it.remove();
                continue;
            }
            if (s > PEAK) {
                release(run);
                continue;
            }
            Vec3 feet = run.feet(s);
            float yaw = mc.player == null ? 0 : (float) Math.toDegrees(Math.atan2(-(mc.player.getX() - feet.x), mc.player.getZ() - feet.z));
            if (run.carried == null && !run.released && run.victim != null) {
                run.carried = StandIn.create(level, run.victim, run.skin, feet, yaw);
                if (run.carried != null) level.addEntity(run.carried);
            }
            if (run.carried == null) continue;
            StandIn.moveTo(run.carried, feet);
            StandIn.face(run.carried, yaw);
        }
    }

    private static void release(Run run) {
        run.released = true;
        ClientLevel level = Minecraft.getInstance().level;
        if (run.carried != null && level != null) level.removeEntity(run.carried.getId(), Entity.RemovalReason.DISCARDED);
        run.carried = null;
    }

    public void render(World3D world) {
        if (runs.isEmpty()) return;
        if (solid == null) {
            solid = new FxMesh("ruhtles_angel_solid", Pipelines.ANGEL_SOLID, true);
            glow = new FxMesh("ruhtles_angel_glow", Pipelines.ANGEL_GLOW, false);
        }
        Vec3 camera = world.camera();
        solid.begin(camera);
        glow.begin(camera);
        float bloom = 0;
        float glareMax = 0;
        for (Run run : runs) {
            render(run, camera);
            float s = run.seconds();
            float presence = presence(run, camera, s);
            bloom = Math.max(bloom, bloomCurve(s) * presence);
            glareMax = Math.max(glareMax, glareCurve(s) * presence);
        }
        solid.submit(world);
        glow.submit(world);
        AngelBloom.drive(0.6f * bloom, 0.86f - 0.2f * glareMax, 0.55f + 0.45f * glareMax, 0.55f);
    }

    private static float presence(Run run, Vec3 camera, float s) {
        Vec3 chest = run.feet(Math.min(s, PEAK)).add(0, run.height * 0.6, 0);
        float near = AngelLight.clamp((float) (1 - (camera.distanceTo(chest) - 12) / 36));
        return Projector.toScreen(chest) == null ? near * 0.4f : near;
    }

    private static float bloomCurve(float s) {
        if (s < 0.5f) return 1 - 0.5f * s / 0.5f;
        if (s < GLARE) return 0.5f + 0.06f * (float) Math.sin(s * 2.1);
        if (s < PEAK) return 0.5f + 0.5f * AngelLight.clamp((s - GLARE) / (PEAK - GLARE));
        if (s < CROSS_END) return 1 - 0.35f * AngelLight.clamp((s - PEAK) / (CROSS_END - PEAK));
        return 0.65f * (1 - AngelLight.clamp((s - CROSS_END) / (LIFE - CROSS_END)));
    }

    private static float glareCurve(float s) {
        if (s < GLARE) return 0;
        if (s < PEAK) return AngelLight.clamp((s - GLARE) / (PEAK - GLARE));
        return 1 - AngelLight.clamp((s - PEAK) / 1.2f);
    }

    private void render(Run run, Vec3 camera) {
        float s = run.seconds();
        double ground = run.at.y + 0.03;
        solid.time(s).floor(ground);
        glow.time(s).floor(ground);
        Vec3 feet = run.feet(Math.min(s, PEAK));
        Vec3 toCamera = new Vec3(camera.x - feet.x, 0, camera.z - feet.z);
        Vec3 back = toCamera.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : toCamera.normalize().scale(-1);
        Vec3 right = new Vec3(-back.z, 0, back.x);
        Vec3 chest = feet.add(0, run.height * 0.6, 0);
        double scale = run.scale;
        float vanish = s < PEAK ? 1 : 1 - AngelLight.clamp((s - PEAK) / 0.18f);
        float glare = AngelLight.clamp((s - GLARE) / (PEAK - GLARE));

        if (vanish > 0.001f) {
            appear(run, camera, feet, chest, s);
            glow.style(FxMesh.SHELL, 60, Color.withAlpha(WARM, Math.min(1, (0.16f + 0.4f * glare) * vanish)), 0);
            glow.sphere(chest.add(back.scale(0.4)), (1.8 + 2.8 * glare) * scale, 10, 18);
            float unfold = (float) AngelLight.easeOutBack(AngelLight.clamp(s / UNFURL));
            Vec3 shoulder = feet.add(0, run.height * 0.74, 0).add(back.scale(0.16 * scale));
            wings.render(solid, glow, camera, shoulder, right, back, scale, s, unfold, glare, vanish, flap(s), ground + 0.12);
            float drop = AngelLight.clamp(s / 0.6f);
            double lift = (1 - AngelLight.ease(drop)) * 1.2;
            Vec3 haloCenter = feet.add(0, run.height + 0.34 * scale + Math.sin(s * 2.3) * 0.03 + lift, 0);
            AngelLight.halo(solid, glow, camera, haloCenter, right, back, scale, s, vanish * AngelLight.ease(drop), glare);
            run.particles.motes(glow, camera, feet, right, back, s, AngelLight.clamp((s - 0.3f) / 0.8f) * vanish);
        }
        float sigil = AngelLight.clamp((s - 0.25f) / 0.7f) * (s < PEAK ? 1 : 1 - AngelLight.clamp((s - PEAK) / 0.9f));
        if (sigil > 0.001f) AngelLight.sigil(glow, run.at.add(0, 0.05, 0), scale, s, sigil * (0.75f + 0.25f * glare), s < PEAK ? glare : 1);
        if (s > GLARE && s < PEAK + 0.6f) {
            float k = s < PEAK ? glare : 1 - AngelLight.clamp((s - PEAK) / 0.6f);
            AngelLight.sphere(glow, chest, (0.6 + 4.2 * AngelLight.ease(glare)) * scale, Color.withAlpha(WARM, 0.75f * k), 0.25f);
            AngelLight.sphere(glow, chest, (0.3 + 1.6 * glare) * scale, Color.withAlpha(WHITE, k), 0.9f);
        }
        if (s > PEAK - 0.05f && s < CROSS_END) {
            float k = AngelLight.clamp((s - (PEAK - 0.05f)) / (CROSS_END - PEAK + 0.05f));
            if (run.crossRight == null) run.crossRight = right;
            AngelLight.cross(glow, camera, chest, run.crossRight, ground, scale, k, s, run.rayLengths, run.rayDirections);
        }
        if (s > SPARKS - 0.6f) run.particles.burst(solid, glow, camera, run.at, right, back, s);
        run.particles.column(glow, run.at, (s - 3.35f) / 2.3f);
    }

    private void appear(Run run, Vec3 camera, Vec3 feet, Vec3 chest, float s) {
        if (s > 0.9f) return;
        float k = s / 0.9f;
        float flash = 1 - AngelLight.clamp(s / 0.45f);
        if (flash > 0) {
            glow.style(FxMesh.SHELL, 61, Color.withAlpha(WHITE, 0.8f * flash), 0.3f);
            glow.sphere(chest, (0.9 + 2 * (1 - flash)) * run.scale, 10, 18);
            Vec3[] axes = FxMesh.tumble(s * 2, 0.4 + s, s * 0.7);
            glow.style(FxMesh.TUBE, 62, Color.withAlpha(WHITE, flash), 0.6f);
            glow.sparkle(chest, axes[0], axes[1], axes[2], 2.4 * run.scale * (1 - flash * 0.5), 0.12 * run.scale);
        }
        double wave = (0.6 + 3.4 * AngelLight.ease(k)) * run.scale * 0.8;
        glow.style(FxMesh.SHELL, 63, Color.withAlpha(GOLD, 0.8f * (1 - k)), 0.5f);
        glow.torus(run.at.add(0, 0.08, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 1, 0), wave, 0.09 * run.scale * (1 - k * 0.6), 72, 8);
        AngelLight.pillar(glow, run.at, feet.add(0, run.height + 3.5 * run.scale * AngelLight.ease(k), 0), 0.5 * run.scale * (1 - k * 0.5),
            Color.withAlpha(WARM, 0.6f * (1 - k)), Color.withAlpha(WHITE, 0.9f * (1 - k)));
    }

    private static double flap(float s) {
        double breath = Math.sin(s * 2.1) * Math.toRadians(5);
        if (s < GLARE) return breath;
        double beat = AngelLight.clamp((s - GLARE) / (PEAK - GLARE));
        return breath + Math.sin(beat * Math.PI) * Math.toRadians(-16) + beat * Math.toRadians(12);
    }

    public void hud(Renderer2D r) {
        for (Run run : runs) {
            float s = run.seconds();
            Vec3 chest = run.feet(Math.min(s, PEAK)).add(0, run.height * 0.6, 0);
            double distance = Projector.cameraPos().distanceTo(chest);
            float near = AngelLight.clamp((float) (1 - (distance - 10) / 30));
            if (near <= 0) continue;
            float[] screen = Projector.toScreen(chest);
            float inView = screen == null ? 0.35f : 1;
            float glare = glareAt(s) * near * inView;
            if (glare > 0.003f) r.rect(0, 0, r.width(), r.height(), Color.multiplyAlpha(0xFFFFF6E2, glare));
            if (screen == null) continue;
            float bloom = 0;
            if (s < 0.5f) bloom = 0.45f * (1 - s / 0.5f);
            if (s > GLARE && s < CROSS_END) {
                float rise = s < PEAK ? AngelLight.clamp((s - GLARE) / (PEAK - GLARE)) : 1 - AngelLight.clamp((s - PEAK) / (CROSS_END - PEAK));
                bloom = Math.max(bloom, 0.5f * rise);
            }
            bloom *= near;
            if (bloom < 0.003f) continue;
            float size = (float) (r.height() * (0.25 + 0.6 * bloom) * Math.min(1, 12 / Math.max(distance, 1)) + 60);
            r.shadow(screen[0] - size / 2, screen[1] - size / 2, size, size, size / 2, size * 0.6f, Color.multiplyAlpha(0xFFFFE9B8, bloom));
        }
    }

    private static float glareAt(float s) {
        if (s < GLARE || s > PEAK + 0.75f) return 0;
        if (s < PEAK) {
            float t = (s - GLARE) / (PEAK - GLARE);
            return 0.9f * t * t;
        }
        return 0.9f * (1 - AngelLight.ease((s - PEAK) / 0.75f));
    }
}
