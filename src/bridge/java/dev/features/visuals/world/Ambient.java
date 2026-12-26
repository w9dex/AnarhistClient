package dev.features.visuals.world;

import dev.ui.kit.Animation;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.SakuraPetals;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class Ambient extends Module {
    private static final int MAPLE = 0xFFE8542E;

    private final BooleanSetting petals = add(new BooleanSetting("Petals", "Cherry blossom petals drift down around you", true));
    private final BooleanSetting leaves = add(new BooleanSetting("Maple Leaves", "Red autumn leaves drift down around you", false));
    private final NumberSetting density = add(new NumberSetting("Density", "How many petals and leaves fall", 1, 0.2, 3, 0.1));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far around you", 14, 6, 32, 1));
    private final BooleanSetting fireflies = add(new BooleanSetting("Fireflies", "Fireflies blink near the ground", true));
    private final BooleanSetting nightOnly = add(new BooleanSetting("Only At Night", "Fireflies only come out at night", true).visibleWhen(fireflies::isEnabled));
    private final BooleanSetting mist = add(new BooleanSetting("Mist", "Soft mist creeps along the ground", true));

    private final SakuraPetals sakura = new SakuraPetals();
    private final SakuraPetals maple = new SakuraPetals();
    private final List<Firefly> flies = new ArrayList<>();
    private final List<Wisp> wisps = new ArrayList<>();
    private double petalTimer;
    private double leafTimer;
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    private static final class Firefly {
        double x, y, z;
        double phase;
        double speed;
    }

    private static final class Wisp {
        double x, y, z;
        double vx, vz;
        double size;
        double phase;
        float life;
        boolean dying;
    }

    private double windAngle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
    private Vec3 lastPlayer;

    public Ambient() {
        super("Ambient", "Falling petals, fireflies and mist around you", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        sakura.clear();
        maple.clear();
        flies.clear();
        wisps.clear();
        lastPlayer = null;
        lastFrame = 0;
        petalTimer = leafTimer = 0;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) return;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        if (mc.isPaused()) delta = 0;
        float time = (System.currentTimeMillis() - start) / 1000f;
        Vec3 center = player.getPosition(event.partialTicks);
        double r = radius.get();

        petalTimer += delta * 14 * density.get();
        leafTimer += delta * 10 * density.get();
        if (petals.isEnabled() && !AmbientSeasons.hasCustomWeather()) {
            while (petalTimer >= 1) {
                petalTimer -= 1;
                spawnFalling(mc, sakura, center, r);
            }
        } else petalTimer = 0;
        if (leaves.isEnabled() && !AmbientSeasons.hasCustomWeather()) {
            while (leafTimer >= 1) {
                leafTimer -= 1;
                spawnFalling(mc, maple, center, r);
            }
        } else leafTimer = 0;
        sakura.render(event.world, 0, 0);
        maple.render(event.world, MAPLE, 0.85f);

        boolean night = mc.level.isDarkOutside();
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        if (fireflies.isEnabled() && (night || !nightOnly.isEnabled())) {
            drawFireflies(mc, light, event.world.camera(), center, r, time, delta);
        } else {
            flies.clear();
        }
        light.submit();

        if (mist.isEnabled()) {
            World3D.Mesh fog = event.world.mesh(World3D.Layer.FILL);
            drawMist(mc, fog, center, r, time, delta);
            fog.submit();
        } else {
            wisps.clear();
        }
    }

    private static void spawnFalling(Minecraft mc, SakuraPetals system, Vec3 center, double radius) {
        if (system.size() > 450) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(Math.PI * 2);
        double distance = Math.sqrt(random.nextDouble()) * radius;
        double x = center.x + Math.cos(angle) * distance;
        double z = center.z + Math.sin(angle) * distance;
        double ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
        if (ground > center.y + 3) return;
        system.fall(new Vec3(x, Math.max(center.y, ground) + 5 + random.nextDouble() * 6, z), ground);
    }

    private void drawFireflies(Minecraft mc, World3D.Mesh light, Vec3 camera, Vec3 center, double radius, float time, float delta) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int wanted = (int) (30 * density.get());
        while (flies.size() < wanted) {
            Firefly fly = new Firefly();
            double angle = random.nextDouble(Math.PI * 2);
            double distance = 2 + random.nextDouble() * radius;
            fly.x = center.x + Math.cos(angle) * distance;
            fly.z = center.z + Math.sin(angle) * distance;
            fly.y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(fly.x), (int) Math.floor(fly.z)) + 0.4 + random.nextDouble() * 1.6;
            fly.phase = random.nextDouble() * 100;
            fly.speed = 0.3 + random.nextDouble() * 0.5;
            flies.add(fly);
        }
        flies.removeIf(fly -> Math.hypot(fly.x - center.x, fly.z - center.z) > radius + 4);
        for (Firefly fly : flies) {
            double t = time * fly.speed + fly.phase;
            fly.x += Math.cos(t * 0.9) * 0.5 * delta;
            fly.z += Math.sin(t * 0.7) * 0.5 * delta;
            fly.y += Math.sin(t * 1.3) * 0.18 * delta;
            float blink = (float) Math.pow(Math.max(0, Math.sin(time * 1.6 + fly.phase)), 3);
            if (blink < 0.02f) continue;
            Vec3 at = new Vec3(fly.x, fly.y, fly.z);
            JapanFx.glow(light, camera, at, 0.28, Color.withAlpha(0xFFC8FF6A, 0.35f * blink));
            JapanFx.glow(light, camera, at, 0.06, Color.withAlpha(0xFFF4FFB0, blink));
        }
    }

    private void drawMist(Minecraft mc, World3D.Mesh fog, Vec3 center, double radius, float time, float delta) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        while (wisps.size() < 26) {
            Wisp wisp = new Wisp();
            double angle = random.nextDouble(Math.PI * 2);
            double distance = 3 + random.nextDouble() * radius;
            wisp.x = center.x + Math.cos(angle) * distance;
            wisp.z = center.z + Math.sin(angle) * distance;
            double ground = ground(mc, wisp.x, wisp.z);
            if (ground > center.y + 2.5 || ground < center.y - 6) {
                wisp.dying = true;
                wisp.life = 0;
            }
            wisp.y = ground + 0.15 + random.nextDouble() * 0.3;
            wisp.size = 2.5 + random.nextDouble() * 3.5;
            wisp.phase = random.nextDouble() * 10;
            wisps.add(wisp);
        }

        windAngle += Math.sin(time * 0.05) * 0.02 * delta;
        double windX = Math.cos(windAngle) * 0.35;
        double windZ = Math.sin(windAngle) * 0.35;
        Vec3 playerVelocity = lastPlayer == null || delta <= 0 ? Vec3.ZERO : center.subtract(lastPlayer).scale(1 / delta);
        if (playerVelocity.lengthSqr() > 400) playerVelocity = Vec3.ZERO;
        lastPlayer = center;

        for (Wisp wisp : wisps) {
            if (Math.hypot(wisp.x - center.x, wisp.z - center.z) > radius + 3) wisp.dying = true;
            double ax = (windX - wisp.vx) * 0.6 + Math.sin(time * 0.4 + wisp.phase) * 0.08;
            double az = (windZ - wisp.vz) * 0.6 + Math.cos(time * 0.33 + wisp.phase) * 0.08;
            double dx = wisp.x - center.x, dz = wisp.z - center.z;
            double dist = Math.max(0.3, Math.hypot(dx, dz));
            double reach = wisp.size * 0.8;
            if (dist < reach) {
                double push = (1 - dist / reach) * (1.2 + playerVelocity.horizontalDistance() * 1.5);
                ax += dx / dist * push;
                az += dz / dist * push;
            }
            wisp.vx += ax * delta;
            wisp.vz += az * delta;
            double drag = Math.exp(-delta * 0.8);
            wisp.vx *= drag;
            wisp.vz *= drag;
            wisp.x += wisp.vx * delta;
            wisp.z += wisp.vz * delta;

            double ground = ground(mc, wisp.x, wisp.z) + 0.2;
            if (ground - wisp.y > 1.3) wisp.dying = true;
            wisp.y += (ground - wisp.y) * Math.min(1, delta * 2.5);

            wisp.life = Animation.clamp01(wisp.life + (wisp.dying ? -delta / 1.2f : delta / 2.0f));
            float shown = Animation.easeInOutCubic(wisp.life);
            if (shown <= 0.01f) continue;
            float breath = (float) (0.5 + 0.5 * Math.sin(time * 0.3 + wisp.phase));
            int white = Color.withAlpha(0xFFF4F1FF, (0.13f * breath + 0.04f) * shown);
            JapanFx.disc(fog, new Vec3(wisp.x, wisp.y, wisp.z), new Vec3(1, 0, 0), new Vec3(0, 0, 1), wisp.size * (0.7 + 0.3 * shown), white, Color.withAlpha(white, 0), 20);
        }
        wisps.removeIf(wisp -> wisp.dying && wisp.life <= 0);
    }

    private static double ground(Minecraft mc, double x, double z) {
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
    }
}
