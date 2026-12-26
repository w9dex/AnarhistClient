package dev.features.visuals.hit;

import dev.features.visuals.world.Rain;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class ImpactFx extends Module {
    private final BooleanSetting hitSparks = add(new BooleanSetting("Hit Sparks", "Sparks fly out of every hit", true));
    private final NumberSetting sparkCount = add(new NumberSetting("Spark Count", "How many sparks a hit throws", 55, 10, 250, 5).visibleWhen(hitSparks::isEnabled));
    private final NumberSetting sparkSpeed = add(new NumberSetting("Spark Speed", "How fast the sparks fly out", 7, 1, 20, 0.5).visibleWhen(hitSparks::isEnabled));
    private final NumberSetting sparkLife = add(new NumberSetting("Spark Life", "How long a spark glows, in milliseconds", 1100, 200, 4000, 25).visibleWhen(hitSparks::isEnabled));
    private final NumberSetting sparkSize = add(new NumberSetting("Spark Size", "How thick the sparks are", 0.012, 0.004, 0.04, 0.001).visibleWhen(hitSparks::isEnabled));
    private final NumberSetting streakLength = add(new NumberSetting("Streak Length", "How long the streak behind a fast spark is", 1, 0.2, 3, 0.1).visibleWhen(hitSparks::isEnabled));
    private final BooleanSetting bounce = add(new BooleanSetting("Bounce", "Sparks bounce off blocks instead of going out", true).visibleWhen(hitSparks::isEnabled));
    private final BooleanSetting fragments = add(new BooleanSetting("Fragments", "A spark hitting a block hard breaks into smaller ones", true).visibleWhen(() -> hitSparks.isEnabled() && bounce.isEnabled()));
    private final BooleanSetting flash = add(new BooleanSetting("Flash", "A short flash where the hit landed", true).visibleWhen(hitSparks::isEnabled));
    private final BooleanSetting smoke = add(new BooleanSetting("Smoke", "A little puff of smoke", true).visibleWhen(hitSparks::isEnabled));
    private final BooleanSetting embers = add(new BooleanSetting("Embers", "A few light embers that float in the warm air", true).visibleWhen(hitSparks::isEnabled));

    private final BooleanSetting killEffect = add(new BooleanSetting("Kill Effect", "A fountain of sparks where something dies", true));
    private final NumberSetting killGlitter = add(new NumberSetting("Fountain Sparks", "How many sparks the fountain throws", 320, 50, 1500, 10).visibleWhen(killEffect::isEnabled));
    private final NumberSetting killStreaks = add(new NumberSetting("Falling Streaks", "How many thin streaks rain down around it", 120, 0, 600, 10).visibleWhen(killEffect::isEnabled));
    private final NumberSetting killRadius = add(new NumberSetting("Rain Radius", "How wide the rain of streaks is", 5, 0.5, 20, 0.5).visibleWhen(killEffect::isEnabled));
    private final NumberSetting killHeight = add(new NumberSetting("Fountain Height", "How high the fountain shoots", 3.5, 1, 12, 0.5).visibleWhen(killEffect::isEnabled));
    private final NumberSetting killDuration = add(new NumberSetting("Duration", "How long the fountain keeps going, in milliseconds", 1600, 400, 5000, 50).visibleWhen(killEffect::isEnabled));
    private final BooleanSetting onlyMyKills = add(new BooleanSetting("Only My Kills", "Only for what you hit in the last three seconds", true).visibleWhen(killEffect::isEnabled));

    private final ModeSetting colorMode = add(new ModeSetting("Color", "Molten metal colors, the accent or your own color", "Molten", List.of("Molten", "Theme", "Custom")));
    private final ColorSetting customColor = add(new ColorSetting("Custom Color", "", 0xFFB9D7FF).visibleWhen(() -> colorMode.is("Custom")));
    private final NumberSetting whiteCore = add(new NumberSetting("White Core", "How white hot the middle of a spark is", 0.7, 0, 1, 0.05));
    private final NumberSetting gravity = add(new NumberSetting("Gravity", "How hard the sparks fall", 1, 0.2, 2, 0.05));
    private final BooleanSetting test = add(new BooleanSetting("Test", "Sets off both effects in front of you every 2.5 seconds", false));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "The light shows through blocks", false));

    private static final int SPARK = 0, EMBER = 1, FLASH = 2, SMOKE = 3, STEAM = 4, RAIN = 5;
    private static final float MAX_STEP = 1f / 120f;
    private static final float SHUTTER = 0.03f;
    private static final float G = 9.8f;
    private static final int CAP = 7000;

    private static final class Fx {
        int type;
        double x, y, z, vx, vy, vz;
        float age, life;
        float size;
        float temp = 1, cool;
        float drag, grav;
        float restitution, friction;
        int bounces, maxBounces;
        boolean ground, dead;
        float travel;
        float phase;
        int color, gen;
    }

    private final List<Fx> fx = new ArrayList<>();
    private final List<Fx> spawnQueue = new ArrayList<>();
    private final ConcurrentLinkedQueue<ClientboundEntityEventPacket> pendingKills = new ConcurrentLinkedQueue<>();
    private final Map<Integer, Long> attacked = new ConcurrentHashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final Random random = new Random();
    private long lastFrame;
    private long lastTest;


    public ImpactFx() {
        super("ImpactFx", "Sparks with real physics on a hit and a spark fountain on a kill", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        reset();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    private void reset() {
        fx.clear();
        spawnQueue.clear();
        pendingKills.clear();
        attacked.clear();
    }

    private int baseColor() {
        return colorMode.is("Custom") ? customColor.getColor() : Theme.accentNow();
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Entity target = event.entity;
        if (mc.player == null || target == null) return;
        attacked.put(target.getId(), System.currentTimeMillis());
        if (!hitSparks.isEnabled()) return;

        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1);
        AABB box = target.getBoundingBox().inflate(0.1);
        Vec3 hit = box.clip(eye, eye.add(look.scale(6))).orElse(target.position().add(0, target.getBbHeight() * 0.55, 0));
        spawnHitSparks(hit, faceNormal(box, hit, look), look, baseColor());
    }

    private static Vec3 faceNormal(AABB b, Vec3 p, Vec3 look) {
        double[] d = { p.x - b.minX, b.maxX - p.x, p.y - b.minY, b.maxY - p.y, p.z - b.minZ, b.maxZ - p.z };
        int best = 0;
        for (int i = 1; i < 6; i++) if (d[i] < d[best]) best = i;
        if (d[best] > 0.05) return look.reverse();
        return switch (best) {
            case 0 -> new Vec3(-1, 0, 0);
            case 1 -> new Vec3(1, 0, 0);
            case 2 -> new Vec3(0, -1, 0);
            case 3 -> new Vec3(0, 1, 0);
            case 4 -> new Vec3(0, 0, -1);
            default -> new Vec3(0, 0, 1);
        };
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (killEffect.isEnabled() && event.packet instanceof ClientboundEntityEventPacket packet && packet.getEventId() == 3) pendingKills.add(packet);
    }

    private void spawnHitSparks(Vec3 at, Vec3 normal, Vec3 incoming, int color) {
        if (fx.size() > CAP) return;
        int count = sparkCount.getInt();
        float speed = sparkSpeed.getFloat();
        float life = sparkLife.getFloat() / 1000f;
        float size = sparkSize.getFloat();

        Vec3 reflected = incoming.subtract(normal.scale(2 * incoming.dot(normal))).normalize();
        Vec3 base = normal.scale(0.8).add(reflected.scale(0.55)).normalize();
        for (int i = 0; i < count; i++) {
            Vec3 dir = cone(base, 0.95);
            if (dir.dot(normal) < 0.05) dir = dir.add(normal.scale(0.3 - dir.dot(normal))).normalize();
            double v = speed * (0.25 + 1.05 * Math.pow(random.nextDouble(), 0.65)) * (random.nextFloat() < 0.08f ? 1.5 : 1);
            fx.add(spark(at.x, at.y, at.z, dir.x * v, dir.y * v, dir.z * v, life * rnd(0.55f, 1.25f), size * rnd(0.6f, 1.3f), rnd(0.88f, 1f), color));
        }

        if (flash.isEnabled()) {
            Fx f = base(FLASH, at, color);
            f.life = 0.085f;
            f.size = 0.22f + size * 6;
            fx.add(f);
        }
        if (smoke.isEnabled()) {
            int puffs = 3 + random.nextInt(3);
            for (int i = 0; i < puffs; i++) {
                Fx f = base(SMOKE, at.add(normal.scale(0.05)), color);
                Vec3 d = cone(normal, 0.8);
                double v = rnd(0.25, 0.9);
                f.vx = d.x * v;
                f.vy = d.y * v + 0.15;
                f.vz = d.z * v;
                f.life = rnd(0.7f, 1.3f);
                f.size = rnd(0.05f, 0.09f);
                f.drag = 3.2f;
                fx.add(f);
            }
        }
        if (embers.isEnabled()) {
            int n = 2 + random.nextInt(4);
            for (int i = 0; i < n; i++) {
                Vec3 d = cone(normal.add(0, 0.6, 0).normalize(), 0.9);
                double v = rnd(0.4, 1.6);
                Fx f = spark(at.x, at.y, at.z, d.x * v, d.y * v, d.z * v, rnd(1.4f, 2.6f), size * rnd(0.7f, 1.1f), rnd(0.55f, 0.7f), color);
                f.type = EMBER;
                f.drag = 2.4f;
                f.grav = 0.25f;
                f.cool = 0.55f;
                fx.add(f);
            }
        }
    }

    private void spawnKillEffect(Vec3 at, int color) {
        if (fx.size() > CAP) return;
        float duration = killDuration.getFloat() / 1000f;
        float height = killHeight.getFloat();
        float radius = killRadius.getFloat();
        double v0 = Math.sqrt(2 * G * gravity.getFloat() * height) * 1.22;

        Fx burst = base(FLASH, at, color);
        burst.life = 0.16f;
        burst.size = 0.9f;
        fx.add(burst);

        for (int i = 0; i < 12; i++) {
            double a = i / 12.0 * Math.PI * 2 + rnd(0, 0.4);
            Fx f = base(SMOKE, at.add(0, -0.3, 0), color);
            double v = rnd(0.8, 1.6);
            f.vx = Math.cos(a) * v;
            f.vy = rnd(0.1, 0.5);
            f.vz = Math.sin(a) * v;
            f.life = rnd(1.0f, 1.8f);
            f.size = rnd(0.12f, 0.2f);
            f.drag = 2.2f;
            fx.add(f);
        }

        Vec3 up = new Vec3(0, 1, 0);
        int glitter = killGlitter.getInt();
        for (int i = 0; i < glitter; i++) {
            Vec3 d = cone(up, 0.38);
            double v = v0 * rnd(0.45, 1.05);
            Fx f = spark(at.x + rnd(-0.08, 0.08), at.y + rnd(-0.1, 0.1), at.z + rnd(-0.08, 0.08), d.x * v, d.y * v, d.z * v,
                rnd(duration * 0.9f, duration * 1.6f), 0.011f * rnd(0.6f, 1.3f), rnd(0.85f, 1f), color);
            f.age = -(float) (duration * 0.5 * Math.pow(random.nextDouble(), 1.7));
            f.gen = 1;
            fx.add(f);
        }

        for (int i = 0; i < 10; i++) {
            Vec3 d = cone(up, 0.9);
            double v = rnd(0.5, 1.4);
            Fx f = spark(at.x, at.y, at.z, d.x * v, d.y * v, d.z * v, rnd(1.8f, 3.2f), 0.012f * rnd(0.8f, 1.2f), rnd(0.55f, 0.75f), color);
            f.type = EMBER;
            f.drag = 2.0f;
            f.grav = 0.15f;
            f.cool = 0.4f;
            f.age = -rnd(0f, duration * 0.4f);
            fx.add(f);
        }

        int streaks = killStreaks.getInt();
        for (int i = 0; i < streaks; i++) {
            double a = rnd(0, Math.PI * 2);
            double r = Math.sqrt(random.nextDouble()) * radius;
            Fx f = base(RAIN, at.add(Math.cos(a) * r, rnd(0.5, height * 2.5), Math.sin(a) * r), color);
            f.vy = -rnd(9.0, 13.0);
            f.age = -rnd(0f, duration * 0.65f);
            f.life = duration * 1.4f;
            f.size = 0.010f * rnd(0.8f, 1.3f);
            f.phase = rnd(15f, 28f);
            f.temp = 0.85f;
            fx.add(f);
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        if (test.isEnabled() && System.currentTimeMillis() - lastTest > 2500) {
            lastTest = System.currentTimeMillis();
            Vec3 look = mc.player.getViewVector(1);
            Vec3 at = mc.player.getEyePosition().add(look.scale(4));
            spawnHitSparks(at.add(0, 0.4, 0), look.reverse(), look, baseColor());
            spawnKillEffect(at.add(look.scale(2)).add(0, -1, 0), baseColor());
        }

        long now = System.currentTimeMillis();
        attacked.values().removeIf(time -> now - time > 3000);
        for (ClientboundEntityEventPacket packet; (packet = pendingKills.poll()) != null; ) {
            Entity dead = packet.getEntity(level);
            if (!(dead instanceof LivingEntity) || dead == mc.player) continue;
            if (onlyMyKills.isEnabled() && !attacked.containsKey(dead.getId())) continue;
            spawnKillEffect(dead.position().add(0, dead.getBbHeight() * 0.5, 0), baseColor());
        }

        long nano = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min((nano - lastFrame) / 1.0e9f, 0.05f);
        lastFrame = nano;
        if (fx.isEmpty()) return;
        if (dt > 0) simulate(level, dt);
        if (!fx.isEmpty()) render(level, event.world);
    }

    private void simulate(ClientLevel level, float dt) {
        int steps = Math.max(1, (int) Math.ceil(dt / MAX_STEP));
        float h = dt / steps;
        float gravityScale = gravity.getFloat();
        boolean doBounce = bounce.isEnabled();

        for (Fx f : fx) {
            f.age += dt;
            if (f.age < 0) continue;
            if (f.age >= f.life) {
                f.dead = true;
                continue;
            }
            switch (f.type) {
                case SPARK, EMBER -> {
                    for (int s = 0; s < steps && !f.dead; s++) stepSpark(level, f, h, gravityScale, doBounce);
                    float k = f.cool * (f.ground ? 3 : 1);
                    f.temp = Math.max(0, f.temp - f.temp * k * dt);
                    if (f.temp < 0.05f) f.dead = true;
                }
                case RAIN -> {
                    for (int s = 0; s < steps && !f.dead; s++) stepRain(level, f, h);
                }
                case SMOKE, STEAM -> {
                    double damp = Math.exp(-f.drag * dt);
                    f.vx *= damp;
                    f.vz *= damp;
                    f.vy = f.vy * damp + (f.type == STEAM ? 0.9 : 0.35) * dt;
                    f.x += f.vx * dt;
                    f.y += f.vy * dt;
                    f.z += f.vz * dt;
                }
                default -> {
                }
            }
        }
        fx.removeIf(f -> f.dead);
        if (!spawnQueue.isEmpty()) {
            if (fx.size() < CAP) fx.addAll(spawnQueue);
            spawnQueue.clear();
        }
    }

    private void stepSpark(ClientLevel level, Fx f, float h, float gravityScale, boolean doBounce) {
        if (f.ground) {
            double damp = Math.exp(-6.5 * h);
            f.vx *= damp;
            f.vz *= damp;
            f.vy = 0;
            double nx = f.x + f.vx * h, nz = f.z + f.vz * h;
            if (hit(level, f.x, f.y, f.z, nx, f.y, nz) != null) {
                f.vx = 0;
                f.vz = 0;
            } else {
                f.x = nx;
                f.z = nz;
            }
            if (hit(level, f.x, f.y, f.z, f.x, f.y - 0.04, f.z) == null) f.ground = false;
            return;
        }

        double speed = Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz);
        double damp = Math.max(0, 1 - (f.drag + 0.05 * speed) * h);
        f.vx *= damp;
        f.vy = f.vy * damp - f.grav * gravityScale * h;
        f.vz *= damp;
        if (f.type == EMBER) {
            double t = f.age * 3.0 + f.phase;
            f.vx += Math.sin(t * 1.7) * 1.2 * h;
            f.vz += Math.cos(t * 1.3) * 1.2 * h;
            f.vy += Math.sin(t * 2.1) * 0.6 * h;
        }

        double nx = f.x + f.vx * h, ny = f.y + f.vy * h, nz = f.z + f.vz * h;
        BlockHitResult hit = hit(level, f.x, f.y, f.z, nx, ny, nz);
        if (hit == null) {
            f.travel += (float) (speed * h);
            f.x = nx;
            f.y = ny;
            f.z = nz;
            if (inFluid(level, f.x, f.y, f.z)) quench(f);
            return;
        }
        if (hit.isInside() || !doBounce) {
            f.dead = true;
            return;
        }

        Direction side = hit.getDirection();
        double mx = side.getStepX(), my = side.getStepY(), mz = side.getStepZ();
        Vec3 p = hit.getLocation();
        f.x = p.x + mx * 0.004;
        f.y = p.y + my * 0.004;
        f.z = p.z + mz * 0.004;

        double vn = f.vx * mx + f.vy * my + f.vz * mz;
        double impact = -vn;
        double tx = f.vx - vn * mx, ty = f.vy - vn * my, tz = f.vz - vn * mz;
        double restitution = f.restitution * rnd(0.7, 1.25);
        double friction = f.friction * rnd(0.8, 1.1);
        f.vx = tx * friction - vn * restitution * mx;
        f.vy = ty * friction - vn * restitution * my;
        f.vz = tz * friction - vn * restitution * mz;

        double out = Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz) * 0.28;
        f.vx += rnd(-out, out);
        f.vy += rnd(-out, out);
        f.vz += rnd(-out, out);
        double into = f.vx * mx + f.vy * my + f.vz * mz;
        if (into < 0) {
            f.vx -= into * mx * 1.1;
            f.vy -= into * my * 1.1;
            f.vz -= into * mz * 1.1;
        }

        f.bounces++;
        f.travel = 0;
        f.temp *= 0.93f;

        if (f.type == SPARK && f.gen == 0 && impact > 2.6 && fragments.isEnabled() && random.nextFloat() < 0.4f) {
            int pieces = 2 + random.nextInt(2);
            double v = Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz);
            Vec3 normal = new Vec3(mx, my, mz);
            Vec3 dir = v > 1.0e-4 ? new Vec3(f.vx / v, f.vy / v, f.vz / v) : normal;
            for (int j = 0; j < pieces; j++) {
                Vec3 d = cone(dir.add(normal.scale(0.3)).normalize(), 0.7);
                double pv = Math.max(v, impact * 0.5) * rnd(0.45, 0.85);
                Fx piece = spark(f.x, f.y, f.z, d.x * pv, d.y * pv, d.z * pv, Math.max(0.15f, (f.life - f.age) * rnd(0.4f, 0.75f)),
                    f.size * rnd(0.5f, 0.7f), Math.min(1, f.temp * 1.03f), f.color);
                piece.gen = f.gen + 1;
                spawnQueue.add(piece);
            }
            f.size *= 0.8f;
        }

        double after = Math.abs(f.vx * mx + f.vy * my + f.vz * mz);
        if (my > 0.5 && (after < 1.1 || f.bounces >= f.maxBounces)) {
            f.ground = true;
            f.vy = 0;
        } else if (f.bounces > f.maxBounces + 2) {
            f.cool *= 1.5f;
        }
    }

    private void stepRain(ClientLevel level, Fx f, float h) {
        double nx = f.x + f.vx * h, ny = f.y + f.vy * h, nz = f.z + f.vz * h;
        BlockHitResult hit = hit(level, f.x, f.y, f.z, nx, ny, nz);
        if (hit == null) {
            f.x = nx;
            f.y = ny;
            f.z = nz;
            f.travel += (float) (Math.abs(f.vy) * h);
            if (inFluid(level, f.x, f.y, f.z)) f.dead = true;
            return;
        }
        f.dead = true;
        if (hit.isInside() || !bounce.isEnabled() || fx.size() + spawnQueue.size() > CAP / 2) return;
        Vec3 p = hit.getLocation();
        Direction side = hit.getDirection();
        Vec3 normal = new Vec3(side.getStepX(), side.getStepY(), side.getStepZ());
        int n = 1 + random.nextInt(2);
        for (int j = 0; j < n; j++) {
            Vec3 d = cone(normal, 0.9);
            double v = rnd(1.0, 2.6);
            Fx splash = spark(p.x + normal.x * 0.01, p.y + normal.y * 0.01, p.z + normal.z * 0.01, d.x * v, d.y * v, d.z * v,
                rnd(0.25f, 0.5f), f.size * 0.6f, 0.8f, f.color);
            splash.gen = 2;
            spawnQueue.add(splash);
        }
    }

    private void quench(Fx f) {
        f.dead = true;
        if (fx.size() + spawnQueue.size() > CAP || random.nextFloat() > 0.5f) return;
        Fx steam = new Fx();
        steam.type = STEAM;
        steam.x = f.x;
        steam.y = f.y + 0.05;
        steam.z = f.z;
        steam.vy = 0.4;
        steam.life = rnd(0.5f, 0.9f);
        steam.size = rnd(0.03f, 0.06f);
        steam.drag = 2.5f;
        steam.phase = rnd(0f, 6.28f);
        steam.color = f.color;
        spawnQueue.add(steam);
    }

    private BlockHitResult hit(ClientLevel level, double x, double y, double z, double nx, double ny, double nz) {
        Vec3 from = null;
        Vec3 to = null;
        int bx = Mth.floor(nx), by = Mth.floor(ny), bz = Mth.floor(nz);
        int sx = Mth.floor(x), sy = Mth.floor(y), sz = Mth.floor(z);
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1 && sx == bx && sy == by && sz == bz) break;
            if (pass == 0) pos.set(bx, by, bz);
            else pos.set(sx, sy, sz);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            if (from == null) {
                from = new Vec3(x, y, z);
                to = new Vec3(nx, ny, nz);
            }
            BlockHitResult result = shape.clip(from, to, pos.immutable());
            if (result != null) return result;
        }
        return null;
    }

    private boolean inFluid(ClientLevel level, double x, double y, double z) {
        return !level.getFluidState(pos.set(Mth.floor(x), Mth.floor(y), Mth.floor(z))).isEmpty();
    }

    private void render(ClientLevel level, World3D world) {
        World3D.Mesh smokeMesh = world.mesh(World3D.Layer.FILL);
        World3D.Mesh light = world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        float white = whiteCore.getFloat();
        float blur = streakLength.getFloat();
        boolean molten = colorMode.is("Molten");

        for (Fx f : fx) {
            if (f.age < 0 || f.dead) continue;
            switch (f.type) {
                case SPARK -> {
                    float t = f.temp;
                    float intensity = glow(t) * (0.88f + 0.12f * Mth.sin(f.age * 55 + f.phase));
                    if (intensity < 0.01f) continue;
                    int color = heat(molten, f.color, t);
                    float core = whiteLevel(white, t);
                    float w = f.size * (0.5f + 0.5f * t);
                    double speed = Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz);
                    float length = (float) Math.min(speed * SHUTTER * blur, 1.1);
                    length = Math.min(length, f.travel + w);
                    if (!f.ground && length >= w * 1.5f && speed > 1.0e-4) {
                        double k = length / speed;
                        segment(light, f.x - f.vx * k, f.y - f.vy * k, f.z - f.vz * k, f.x, f.y, f.z, w * 0.3f, w, intensity * 0.05f, intensity, color, core);
                    }
                    float radius = w * (1.9f + 1.6f * t) * (f.ground ? 0.8f : 1);
                    board(light, f.x, f.y, f.z, radius, f.phase, color, intensity * (0.45f + 0.55f * t), core);
                }
                case EMBER -> {
                    float t = f.temp;
                    float flicker = 0.55f + 0.45f * Mth.sin(f.age * 13 + f.phase) * Mth.sin(f.age * 7.3f + f.phase * 2);
                    float alpha = glow(t) * flicker * Math.min(1, f.age * 8) * Math.min(1, (f.life - f.age) * 2.5f);
                    if (alpha < 0.01f) continue;
                    board(light, f.x, f.y, f.z, f.size * 3.2f, f.phase, heat(molten, f.color, t), alpha, whiteLevel(white * 0.5f, t));
                }
                case FLASH -> {
                    float p = f.age / f.life;
                    float alpha = (1 - p) * (1 - p);
                    int color = heat(molten, f.color, 1 - 0.35f * p);
                    board(light, f.x, f.y, f.z, f.size * (0.55f + 0.6f * (float) Math.sqrt(p)), f.phase, color, alpha, whiteLevel(white, 1));
                    board(light, f.x, f.y, f.z, f.size * 2.4f, 0, color, alpha * 0.35f, 0);
                }
                case SMOKE, STEAM -> {
                    float p = f.age / f.life;
                    boolean steam = f.type == STEAM;
                    float alpha = Mth.clamp(p * 10, 0, 1) * (float) Math.pow(1 - p, 1.6) * (steam ? 0.45f : 0.32f);
                    if (alpha < 0.005f) continue;
                    int color = steam ? 0xFFE6ECF0 : smokeColor(level, f.x, f.y, f.z);
                    float radius = f.size * (1 + p * (steam ? 3 : 4.5f));
                    board(smokeMesh, f.x, f.y, f.z, radius, f.phase + f.age * (f.phase < Mth.PI ? 0.6f : -0.6f), color, alpha, 0);
                }
                case RAIN -> {
                    float alpha = Math.min(1, f.age * 6) * Math.min(1, (f.life - f.age) * 4);
                    if (alpha < 0.01f) continue;
                    float length = Math.min(f.size * f.phase, f.travel + f.size);
                    if (length < f.size * 2) continue;
                    segment(light, f.x, f.y + length, f.z, f.x, f.y, f.z, f.size, f.size, alpha, alpha, heat(molten, f.color, f.temp), whiteLevel(white, 0.9f));
                }
                default -> {
                }
            }
        }
        smokeMesh.submit();
        light.submit();
    }

    private static float glow(float t) {
        float x = Mth.clamp((t - 0.05f) / 0.3f, 0, 1);
        return x * x * (3 - 2 * x) * (0.6f + 0.4f * t);
    }

    private static float whiteLevel(float white, float t) {
        return white * Mth.clamp((t - 0.35f) / 0.5f, 0, 1);
    }

    private static final float[][] HEAT = {
        { 0.00f, 70, 8, 2 },
        { 0.12f, 140, 20, 4 },
        { 0.25f, 215, 55, 10 },
        { 0.42f, 255, 115, 25 },
        { 0.60f, 255, 172, 62 },
        { 0.78f, 255, 222, 135 },
        { 0.92f, 255, 246, 220 },
        { 1.00f, 255, 255, 255 },
    };

    private static int heat(boolean molten, int tint, float t) {
        t = Mth.clamp(t, 0, 1);
        if (molten) {
            for (int i = 1; i < HEAT.length; i++) {
                if (t <= HEAT[i][0]) {
                    float[] a = HEAT[i - 1];
                    float[] b = HEAT[i];
                    float k = (t - a[0]) / (b[0] - a[0]);
                    return Color.rgb((int) Mth.lerp(k, a[1], b[1]), (int) Mth.lerp(k, a[2], b[2]), (int) Mth.lerp(k, a[3], b[3]));
                }
            }
            return Color.WHITE;
        }
        int r = Color.red(tint), g = Color.green(tint), b = Color.blue(tint);
        if (t > 0.75f) {
            float k = (t - 0.75f) / 0.25f * 0.8f;
            return Color.rgb((int) Mth.lerp(k, r, 255), (int) Mth.lerp(k, g, 255), (int) Mth.lerp(k, b, 255));
        }
        float k = 0.35f + 0.65f * t / 0.75f;
        return Color.rgb((int) (r * k), (int) (g * k), (int) (b * k));
    }

    private int smokeColor(ClientLevel level, double x, double y, double z) {
        pos.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        int lightLevel = Math.max(level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken(), level.getBrightness(LightLayer.BLOCK, pos));
        int v = (int) (40 + 110 * Mth.clamp(lightLevel / 15f, 0, 1));
        return Color.rgb(v, v, v);
    }

    private void board(World3D.Mesh mesh, double cx, double cy, double cz, float radius, float rot, int color, float alpha, float core) {
        if (alpha <= 0.004f) return;
        int inner = Color.withAlpha(color, Math.min(1, alpha));
        int clear = Color.withAlpha(color, 0);
        hexagon(mesh, cx, cy, cz, radius, rot, inner, clear);
        if (core > 0.01f) {
            int hot = Color.withAlpha(Color.WHITE, Math.min(1, alpha * core));
            hexagon(mesh, cx, cy, cz, radius * 0.4f, rot, hot, Color.withAlpha(Color.WHITE, 0));
        }
    }

    private static void hexagon(World3D.Mesh mesh, double cx, double cy, double cz, float radius, float rot, int inner, int outer) {
        double eastX = Math.cos(rot), eastZ = Math.sin(rot);
        int shade = Color.multiplyAlpha(inner, 0.78f);
        dev.gfx.world.JapanFx.disc(mesh, cx, cy, cz, eastX, 0, eastZ, 0, 1, 0, radius, inner, outer, 6);
        dev.gfx.world.JapanFx.disc(mesh, cx, cy, cz, -eastZ, 0, eastX, 0, 1, 0, radius, shade, outer, 6);
        dev.gfx.world.JapanFx.disc(mesh, cx, cy, cz, eastX, 0, eastZ, -eastZ, 0, eastX, radius * 0.85f, shade, outer, 6);
    }
    private void segment(World3D.Mesh mesh, double x0, double y0, double z0, double x1, double y1, double z1,
                         float w0, float w1, float a0, float a1, int color, float core) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0e-6) return;
        double axisX = dx / length, axisY = dy / length, axisZ = dz / length;
        boolean upright = Math.abs(axisY) >= 0.85;
        double guideX = upright ? 1 : 0, guideY = upright ? 0 : 1;
        double sideX = -axisZ * guideY;
        double sideY = axisZ * guideX;
        double sideZ = axisX * guideY - axisY * guideX;
        double sideLength = Math.sqrt(sideX * sideX + sideY * sideY + sideZ * sideZ);
        sideX /= sideLength;
        sideY /= sideLength;
        sideZ /= sideLength;
        double crossX = axisY * sideZ - axisZ * sideY;
        double crossY = axisZ * sideX - axisX * sideZ;
        double crossZ = axisX * sideY - axisY * sideX;
        int c0 = Color.withAlpha(color, Mth.clamp(a0, 0, 1));
        int c1 = Color.withAlpha(color, Mth.clamp(a1, 0, 1));
        int clear = Color.withAlpha(color, 0);
        strip(mesh, x0, y0, z0, x1, y1, z1, sideX, sideY, sideZ, w0, w1, c0, c1, clear);
        strip(mesh, x0, y0, z0, x1, y1, z1, crossX, crossY, crossZ, w0, w1, c0, c1, clear);
        if (core > 0.01f) {
            int h0 = Color.withAlpha(Color.WHITE, Mth.clamp(a0 * core, 0, 1));
            int h1 = Color.withAlpha(Color.WHITE, Mth.clamp(a1 * core, 0, 1));
            strip(mesh, x0, y0, z0, x1, y1, z1, sideX, sideY, sideZ, w0 * 0.4f, w1 * 0.4f, h0, h1, Color.withAlpha(Color.WHITE, 0));
        }
    }

    private static void strip(World3D.Mesh mesh, double x0, double y0, double z0, double x1, double y1, double z1,
                              double sx, double sy, double sz, float w0, float w1, int c0, int c1, int clear) {
        for (int side = -1; side <= 1; side += 2) {
            double ex0 = x0 + sx * w0 * side, ey0 = y0 + sy * w0 * side, ez0 = z0 + sz * w0 * side;
            double ex1 = x1 + sx * w1 * side, ey1 = y1 + sy * w1 * side, ez1 = z1 + sz * w1 * side;
            mesh.triangle(x0, y0, z0, c0, x1, y1, z1, c1, ex1, ey1, ez1, clear);
            mesh.triangle(x0, y0, z0, c0, ex1, ey1, ez1, clear, ex0, ey0, ez0, clear);
        }
    }

    private Fx base(int type, Vec3 at, int color) {
        Fx f = new Fx();
        f.type = type;
        f.x = at.x;
        f.y = at.y;
        f.z = at.z;
        f.color = color;
        f.phase = rnd(0f, 6.28f);
        return f;
    }

    private Fx spark(double x, double y, double z, double vx, double vy, double vz, float life, float size, float temp, int color) {
        Fx f = new Fx();
        f.type = SPARK;
        f.x = x;
        f.y = y;
        f.z = z;
        f.vx = vx;
        f.vy = vy;
        f.vz = vz;
        f.life = life;
        f.size = size;
        f.temp = temp;
        f.cool = (float) Math.log(Math.max(1.01, temp / 0.06)) / Math.max(0.1f, life) * rnd(0.85f, 1.15f);
        f.drag = rnd(0.35f, 0.8f);
        f.grav = G;
        f.restitution = rnd(0.25f, 0.5f);
        f.friction = rnd(0.55f, 0.8f);
        f.maxBounces = 2 + random.nextInt(3);
        f.color = color;
        f.phase = rnd(0f, 6.28f);
        return f;
    }

    private Vec3 cone(Vec3 dir, double spread) {
        double z = rnd(-1, 1), a = rnd(0, Math.PI * 2), r = Math.sqrt(1 - z * z);
        Vec3 offset = new Vec3(r * Math.cos(a), z, r * Math.sin(a)).scale(spread * Math.sqrt(random.nextDouble()));
        Vec3 d = dir.add(offset);
        double length = d.length();
        return length < 1.0e-6 ? dir : d.scale(1 / length);
    }

    private double rnd(double a, double b) {
        return a + random.nextDouble() * (b - a);
    }

    private float rnd(float a, float b) {
        return a + random.nextFloat() * (b - a);
    }
}
