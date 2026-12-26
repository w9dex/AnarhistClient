package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class WaterSplash extends Module {
    private static final double DIVE_SPEED = -0.12;
    private static final int WATER = 0xFFD5F3FF;
    private static final int MAX_DROPS = 384;
    private static final double GRAVITY = 11.0;

    private record Swimmer(Vec3 position, boolean wet) {}
    private record Splash(Vec3 center, Vec3 direction, Vec3 current, long born, float power, boolean entry) {}
    private record Drop(Vec3 origin, Vec3 velocity, long born, float impactTime, float size, boolean landedOnWater) {}
    private record Impact(float time, boolean water) {}

    private final BooleanSetting others = add(new BooleanSetting("Other Entities", "Water effects for nearby swimmers and boats", true));
    private final HashMap<Integer, Swimmer> swimmers = new HashMap<>();
    private final ArrayDeque<Splash> splashes = new ArrayDeque<>();
    private final ArrayDeque<Drop> drops = new ArrayDeque<>();
    private ClientLevel previousLevel;

    public WaterSplash() {
        super("WaterSplash", "Splash crowns, foam trails and bubbles when entering or swimming in water", Category.RENDER);
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clear();
    }

    private void clear() {
        swimmers.clear();
        splashes.clear();
        drops.clear();
        previousLevel = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (level != previousLevel) {
            clear();
            previousLevel = level;
        }
        long now = System.nanoTime();
        long tick = level.getGameTime();
        track(level, mc.player, tick, now);
        if (others.isEnabled()) {
            for (Entity entity : level.entitiesForRendering()) {
                if (entity != mc.player && (entity instanceof LivingEntity || entity instanceof AbstractBoat)) {
                    track(level, entity, tick, now);
                }
            }
            if (tick % 40 == 0) swimmers.keySet().removeIf(id -> level.getEntity(id) == null);
        }
        splashes.removeIf(splash -> now - splash.born > 1_400_000_000L);
        drops.removeIf(drop -> {
            if ((now - drop.born) * 1e-9 < drop.impactTime) return false;
            if (drop.landedOnWater && drop.size > 0.027f) {
                Vec3 landing = flight(drop.origin, drop.velocity, drop.impactTime);
                if (level.getFluidState(BlockPos.containing(landing.add(0, -0.017, 0))).is(FluidTags.WATER)) {
                    addSurfaceEffect(level, landing.add(0, 0.014, 0), Vec3.ZERO, now, 0.085f, false);
                }
            }
            return true;
        });
    }

    private void track(ClientLevel level, Entity entity, long tick, long now) {
        if (entity.isSpectator() || entity instanceof WaterAnimal) return;
        Vec3 position = entity.position();
        boolean wet = entity.isInWater() || entity instanceof AbstractBoat
            && level.getFluidState(BlockPos.containing(position.add(0, -0.12, 0))).is(FluidTags.WATER);
        Swimmer before = swimmers.put(entity.getId(), new Swimmer(position, wet));
        if (!wet || before == null || before.position.distanceToSqr(position) > 36) return;
        Vec3 motion = position.subtract(before.position);
        boolean entry = !before.wet;
        boolean stroke = motion.horizontalDistanceSqr() > 0.0025 && (tick + entity.getId()) % 5 == 0;
        if (!entry && !stroke) return;

        Vec3 surface = findSurface(level, position, entity.getBbHeight());
        if (surface != null) {
            boolean dive = entry && motion.y < DIVE_SPEED;
            float power = dive ? (float) Math.clamp(0.85 - motion.y * 2.4, 0.65, 2.1)
                : (float) Math.clamp(0.25 + motion.horizontalDistance(), 0.3, 0.75);
            if (!dive && motion.horizontalDistanceSqr() > 1e-6) surface = surface.add(-motion.x * 0.55, 0, -motion.z * 0.55);
            spawnSplash(level, surface, motion, dive, power, now);
        }
        if (stroke && entity.isUnderWater()) {
            var center = position.add(0, entity.getBbHeight() * 0.5, 0);
            level.addParticle(ParticleTypes.BUBBLE, center.x, center.y, center.z, -motion.x * 0.18, 0.09, -motion.z * 0.18);
        }
    }

    private static Vec3 findSurface(ClientLevel level, Vec3 position, float height) {
        var cursor = BlockPos.containing(position.x, position.y + Math.min(2.6, height + 0.45), position.z);
        for (int i = 0; i < 5; i++, cursor = cursor.below()) {
            var fluid = level.getFluidState(cursor);
            if (!fluid.is(FluidTags.WATER) || level.getFluidState(cursor.above()).is(FluidTags.WATER)) continue;
            double y = cursor.getY() + fluid.getHeight(level, cursor) + 0.012;
            if (y >= position.y - 0.35 && y <= position.y + height + 0.45) return new Vec3(position.x, y, position.z);
        }
        return null;
    }

    private void spawnSplash(ClientLevel level, Vec3 surface, Vec3 motion, boolean entry, float power, long now) {
        addSurfaceEffect(level, surface, new Vec3(motion.x, 0, motion.z).normalize(), now, power, entry);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < (entry ? 20 : 6); i++) {
            double angle = random.nextDouble(Math.PI * 2);
            double outward = random.nextDouble(0.5, 1.65) * power;
            double up = random.nextDouble(0.95, 2.9) * Math.sqrt(power);
            Vec3 velocity = new Vec3(Math.cos(angle) * outward + motion.x * 3, up, Math.sin(angle) * outward + motion.z * 3);
            Impact impact = traceDrop(level, surface, velocity, (float) Math.min(1.25, 2 * up / GRAVITY + 0.36));
            if (drops.size() >= MAX_DROPS) drops.removeFirst();
            drops.add(new Drop(surface, velocity, now, impact.time, random.nextFloat(0.014f, 0.034f) * (0.6f + power * 0.4f), impact.water));
        }
    }

    private static Impact traceDrop(ClientLevel level, Vec3 origin, Vec3 velocity, float life) {
        var player = Minecraft.getInstance().player;
        if (player == null) return new Impact(life, false);
        Vec3 start = origin;
        BlockPos voxel = BlockPos.containing(start);
        float from = 0;
        while (from < life) {
            float to = Math.min(from + 0.045f, life);
            Vec3 end = flight(origin, velocity, to);
            BlockPos next = BlockPos.containing(end);
            if (!voxel.equals(next) || !level.getBlockState(voxel).isAir()) {
                var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, player));
                if (hit.getType() != HitResult.Type.MISS) {
                    double portion = start.distanceTo(hit.getLocation()) / Math.max(1.0e-6, start.distanceTo(end));
                    var state = level.getBlockState(hit.getBlockPos());
                    boolean water = state.getFluidState().is(FluidTags.WATER)
                        && state.getCollisionShape(level, hit.getBlockPos()).isEmpty();
                    return new Impact((float) (from + (to - from) * Math.clamp(portion, 0, 1)), water);
                }
            }
            from = to;
            start = end;
            voxel = next;
        }
        return new Impact(life, false);
    }

    private void addSurfaceEffect(ClientLevel level, Vec3 center, Vec3 direction, long now, float power, boolean entry) {
        if (splashes.size() >= 100) splashes.removeFirst();
        BlockPos pos = BlockPos.containing(center.add(0, -0.13, 0));
        var fluid = level.getFluidState(pos);
        Vec3 current = fluid.is(FluidTags.WATER) ? fluid.getFlow(level, pos).multiply(0.65, 0, 0.65) : Vec3.ZERO;
        splashes.add(new Splash(center, direction, current, now, power, entry));
    }

    private static Vec3 flight(Vec3 origin, Vec3 velocity, double time) {
        return origin.add(velocity.x * time, velocity.y * time - 0.5 * GRAVITY * time * time, velocity.z * time);
    }

    @EventHandler
    private void onRender(WorldRenderEvent event) {
        if (splashes.isEmpty() && drops.isEmpty()) return;
        long now = System.nanoTime();
        var mesh = event.world.mesh(World3D.Layer.TRANSLUCENT);
        Vec3 camera = event.world.camera();
        var frustum = Minecraft.getInstance().gameRenderer.mainCamera().getCullFrustum();
        for (Splash splash : splashes) {
            double time = (now - splash.born) * 1e-9;
            float fade = (float) Math.max(0, 1 - time / 1.4);
            if (fade <= 0) continue;
            double radius = (0.15 + (1 - fade * fade) * 1.45) * splash.power;
            Vec3 crest = splash.center.add(splash.current.scale(time));
            double extent = radius + 0.5;
            if (frustum != null && !frustum.isVisible(new AABB(crest, crest).inflate(extent))) continue;
            boolean near = camera.distanceToSqr(crest) < 24 * 24;
            if (!splash.entry && splash.direction.lengthSqr() > 0) {
                drawWake(mesh, splash, crest, time, fade);
            } else {
                double width = (0.02 + 0.047 * fade) * Math.min(1, splash.power * 2.2);
                JapanFx.ring(mesh, crest, radius, width, Color.withAlpha(WATER, fade * fade * Math.min(0.64f, splash.power * 2)), near ? 32 : 16);
                if (splash.entry && time > 0.12 && time < 0.95) {
                    JapanFx.ring(mesh, crest, radius * 0.67, width * 0.55, Color.withAlpha(WATER, fade * fade * 0.23f), near ? 24 : 12);
                }
            }
            float crownFade = nearFade(camera.distanceTo(splash.center), 0.85, 1.65);
            if (splash.entry && time < 0.34 && crownFade > 0.01f) drawCrown(mesh, splash, time, crownFade);
        }
        for (Drop drop : drops) {
            double time = (now - drop.born) * 1e-9;
            if (time <= 0 || time >= drop.impactTime) continue;
            Vec3 position = flight(drop.origin, drop.velocity, time);
            if (frustum != null && !frustum.isVisible(new AABB(position, position).inflate(drop.size * 3))) continue;
            float visibility = nearFade(camera.distanceTo(position), 0.42, 1.15);
            if (visibility <= 0.01f) continue;
            int color = Color.withAlpha(WATER, (float) Math.min(0.68, (drop.impactTime - time) * 4) * visibility);
            drawDrop(mesh, position, drop.velocity.add(0, -GRAVITY * time, 0), drop.size, color);
        }
        mesh.submit();
    }

    private static void drawWake(World3D.Mesh mesh, Splash splash, Vec3 center, double age, float fade) {
        Vec3 back = splash.direction.scale(-1);
        Vec3 side = new Vec3(back.z, 0, -back.x);
        int clear = Color.withAlpha(WATER, 0);
        double run = Math.min(1.6, age * 1.45) * splash.power;
        for (int sign : new int[] { -1, 1 }) {
            Vec3 wing = side.scale(sign);
            Vec3 last = center.add(back.scale(run * 0.15));
            for (int i = 1; i <= 5; i++) {
                double fraction = i * 0.2;
                Vec3 next = center.add(back.scale(run * fraction)).add(wing.scale(run * fraction * fraction * 0.75));
                double width = 0.035 * fade * fraction;
                int tint = Color.withAlpha(WATER, fade * fade * (float) Math.sin(fraction * Math.PI) * 0.48f);
                if (i == 1) tint = Color.multiplyAlpha(tint, 0.6f);
                mesh.quad(last, tint, next, tint, next.add(wing.scale(width)), clear, last.add(wing.scale(width * 0.6)), clear);
                last = next;
            }
        }
    }

    private static float nearFade(double distance, double start, double end) {
        float t = (float) Math.clamp((distance - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void drawDrop(World3D.Mesh mesh, Vec3 position, Vec3 velocity, double size, int color) {
        Vec3 axis = velocity.lengthSqr() > 1.0e-6 ? velocity.normalize() : JapanFx.UP;
        Vec3 right = axis.cross(Math.abs(axis.y) > 0.92 ? new Vec3(1, 0, 0) : JapanFx.UP).normalize();
        Vec3 across = axis.cross(right);
        Vec3 tip = position.add(axis.scale(size * (1.15 + Math.min(1.55, velocity.length() * 0.36))));
        Vec3 bottom = position.subtract(axis.scale(size));
        int shadow = Color.multiplyAlpha(color, 0.38f);
        int highlight = Color.withAlpha(0xFFECF9FF, ((color >>> 24) / 255f) * 0.8f);
        for (int i = 0; i < 5; i++) {
            double a0 = i * Math.PI * 0.4;
            double a1 = (i + 1) * Math.PI * 0.4;
            Vec3 a = position.add(right.scale(Math.cos(a0) * size)).add(across.scale(Math.sin(a0) * size));
            Vec3 b = position.add(right.scale(Math.cos(a1) * size)).add(across.scale(Math.sin(a1) * size));
            mesh.triangle(tip, highlight, a, color, b, shadow);
            mesh.triangle(bottom, shadow, b, shadow, a, color);
        }
    }
    private static void drawCrown(World3D.Mesh mesh, Splash splash, double age, float visibility) {
        double phase = age / 0.34;
        double radius = (0.17 + phase * 0.68) * splash.power;
        double height = Math.sin(phase * Math.PI) * splash.power * 0.32;
        double seed = splash.center.x * 0.62 + splash.center.z * 0.78;
        float fade = (float) (1 - phase) * visibility;
        int base = Color.withAlpha(0xFF91D1F2, 0.10f * fade);
        int sheet = Color.withAlpha(0xFFB8E5F6, 0.19f * fade);
        int lip = Color.withAlpha(WATER, 0.46f * fade);
        int mist = Color.withAlpha(WATER, 0.06f * fade);
        for (int i = 0; i < 48; i++) {
            double a0 = i * Math.PI / 24;
            double a1 = (i + 1) * Math.PI / 24;
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            double h0 = height * crownHeight(a0, seed);
            double h1 = height * crownHeight(a1, seed);
            Vec3 p0 = splash.center.add(d0.scale(radius));
            Vec3 p1 = splash.center.add(d1.scale(radius));
            Vec3 q0 = p0.add(d0.scale(h0 * 0.18)).add(0, h0 * 0.47, 0);
            Vec3 q1 = p1.add(d1.scale(h1 * 0.18)).add(0, h1 * 0.47, 0);
            Vec3 rim0 = p0.add(d0.scale(h0 * 0.48)).add(0, h0, 0);
            Vec3 rim1 = p1.add(d1.scale(h1 * 0.48)).add(0, h1, 0);
            mesh.quad(p0, base, p1, base, q1, sheet, q0, sheet);
            mesh.quad(q0, sheet, q1, sheet, rim1, lip, rim0, lip);
            mesh.quad(rim0, lip, rim1, lip, rim1.add(d1.scale(h1 * 0.2)).add(0, h1 * 0.19, 0), mist,
                rim0.add(d0.scale(h0 * 0.2)).add(0, h0 * 0.19, 0), mist);
        }
    }

    private static double crownHeight(double angle, double seed) {
        return 0.71 + 0.21 * Math.sin(angle * 5 + seed) + 0.12 * Math.sin(angle * 9 - seed * 1.6)
            + 0.09 * Math.sin(angle * 3 + seed * 0.8);
    }
}
