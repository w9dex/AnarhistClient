package dev.features.visuals.self;

import dev.features.visuals.world.DynamicLights;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public class Svyatach extends Module {
    private final NumberSetting count = add(new NumberSetting("Count", "How many spirits, they fade in and out as the number changes", 3, 1, 150, 1));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFF8FD8FF).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFE070FF).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting size = add(new NumberSetting("Size", "", 1, 0.4, 2.5, 0.05));
    private final NumberSetting tailLength = add(new NumberSetting("Tail", "How long the dotted tail is", 1, 0.3, 2.5, 0.05));
    private final NumberSetting minRadius = add(new NumberSetting("Min Radius", "Nearest they appear and fly to, in blocks", 10, 4, 40, 1));
    private final NumberSetting maxRadius = add(new NumberSetting("Max Radius", "Farthest they appear and fly to, in blocks", 50, 12, 96, 1));
    private final NumberSetting speed = add(new NumberSetting("Speed", "", 1, 0.3, 2.5, 0.05));
    private final NumberSetting lifetime = add(new NumberSetting("Lifetime", "About how long one spirit stays before it bursts and another one appears, seconds", 25, 5, 120, 1));

    private static final double SPACING = 0.045;
    private static final int SPARKS = 9;
    private static final double TRANSITION = 1.1;

    private static final class Spirit {
        Vec3 position;
        Vec3 velocity;
        Vec3 waypoint;
        final Deque<Vec3> tail = new ArrayDeque<>();
        final double seed;
        long added;
        float shown;
        boolean leaving;
        boolean relocating;
        double wanderPhase;
        int steps;
        Vec3 avoid = Vec3.ZERO;
        double life;
        double turnCooldown;

        Spirit(Vec3 position, double seed) {
            this.position = position;
            this.velocity = new Vec3(Math.cos(seed), 0.2, Math.sin(seed)).scale(0.1);
            this.waypoint = position;
            this.seed = seed;
        }
    }

    private final List<Spirit> spirits = new ArrayList<>();
    private final Random random = new Random();
    private long lastNanos;
    private final long start = System.currentTimeMillis();

    public Svyatach() {
        super("Svyatach", "Glowing tadpole spirits with dotted tails roam the world", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        spirits.clear();
    }

    private double rollLife() {
        return lifetime.get() * (0.6 + random.nextDouble() * 0.8);
    }

    private Vec3 pickPlace(LocalPlayer player, ClientLevel level) {
        Vec3 center = player.position();
        double min = Math.min(minRadius.get(), maxRadius.get());
        double max = Math.max(minRadius.get(), maxRadius.get());
        for (int attempt = 0; attempt < 6; attempt++) {
            double r = Math.sqrt(min * min + random.nextDouble() * (max * max - min * min));
            double a = random.nextDouble() * Math.PI * 2;
            int x = (int) Math.floor(center.x + Math.cos(a) * r);
            int z = (int) Math.floor(center.z + Math.sin(a) * r);
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            return new Vec3(x + 0.5, ground + 2.5 + random.nextDouble() * 6, z + 0.5);
        }
        return center.add(0, 4, 0);
    }

    private Vec3 pickPlaceToward(LocalPlayer player, ClientLevel level, Vec3 from, Vec3 direction) {
        Vec3 best = null;
        double bestDot = -2;
        for (int i = 0; i < 6; i++) {
            Vec3 place = pickPlace(player, level);
            Vec3 to = place.subtract(from);
            double length = to.length();
            if (length < 1.0e-3) continue;
            double dot = to.scale(1 / length).dot(direction);
            if (dot > bestDot) {
                bestDot = dot;
                best = place;
            }
        }
        return best != null ? best : from.add(direction.scale(8)).add(0, 2, 0);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return;
        long nanos = System.nanoTime();
        double delta = lastNanos == 0 ? 0 : Math.min((nanos - lastNanos) / 1.0e9, 0.05);
        lastNanos = nanos;
        double time = (System.currentTimeMillis() - start) / 1000.0;

        int wanted = count.getInt();
        int staying = 0;
        for (Spirit spirit : spirits) if (!spirit.leaving || spirit.relocating) staying++;
        for (int added = 0; staying < wanted && added < 6; added++, staying++) {
            Spirit spirit = new Spirit(pickPlace(player, level), random.nextDouble() * 1000);
            spirit.waypoint = pickPlace(player, level);
            spirit.life = rollLife() * (0.3 + random.nextDouble() * 0.7);
            spirits.add(spirit);
        }
        for (int i = spirits.size() - 1; i >= 0 && staying > wanted; i--) {
            Spirit spirit = spirits.get(i);
            if (spirit.leaving && !spirit.relocating) continue;
            spirit.leaving = true;
            spirit.relocating = false;
            staying--;
        }

        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        World3D.Mesh body = event.world.mesh(World3D.Layer.FILL);
        Vec3 camera = event.world.camera();
        double s = size.get() * 0.085;
        int maxPoints = (int) Math.round(60 * tailLength.get());
        for (int k = 0; k < spirits.size(); k++) {
            Spirit spirit = spirits.get(k);
            if (!spirit.leaving) {
                spirit.life -= delta;
                if (spirit.life <= 0) {
                    spirit.leaving = true;
                    spirit.relocating = true;
                }
            }
            spirit.shown = (float) Math.clamp(spirit.shown + (spirit.leaving ? -delta : delta) / TRANSITION, 0, 1);
            if (spirit.leaving && spirit.shown <= 0) {
                if (spirit.relocating) {
                    spirit.position = pickPlace(player, level);
                    spirit.velocity = new Vec3(random.nextDouble() - 0.5, 0.2, random.nextDouble() - 0.5).scale(0.2);
                    spirit.tail.clear();
                    spirit.waypoint = pickPlace(player, level);
                    spirit.life = rollLife();
                    spirit.leaving = false;
                    spirit.relocating = false;
                } else {
                    spirits.remove(k--);
                    continue;
                }
            }
            if (!spirit.leaving && spirit.position.distanceTo(player.position()) > Math.max(minRadius.get(), maxRadius.get()) * 1.6 + 16) {
                spirit.leaving = true;
                spirit.relocating = true;
                if (spirit.position.distanceTo(camera) > 96) spirit.shown = 0;
            }
            double remaining = delta;
            while (remaining > 1.0e-4) {
                double step = Math.min(remaining, 1 / 30.0);
                simulate(spirit, player, level, step);
                remaining -= step;
            }
            Vec3 last = spirit.tail.peekFirst();
            while (last == null || last.distanceTo(spirit.position) >= SPACING * size.get()) {
                Vec3 next = last == null ? spirit.position : last.add(spirit.position.subtract(last).normalize().scale(SPACING * size.get()));
                spirit.tail.addFirst(next);
                spirit.added++;
                last = next;
                if (spirit.position.distanceTo(last) < SPACING * size.get()) break;
            }
            while (spirit.tail.size() > maxPoints) spirit.tail.removeLast();
            double far = spirit.position.distanceTo(camera);
            if (far > 112 || !inView(camera, spirit.position, mc)) continue;
            if (spirit.shown <= 0.002f && !spirit.leaving) continue;
            draw(light, body, camera, spirit, s, time, far > 40);
        }
        body.submit();
        light.submit();
    }

    private int colorAt(Spirit spirit, double along, double time) {
        return ColorFx.color(style, color, color2, (float) ((spirit.seed * 0.13 + along * 0.6) % 1), (float) time);
    }

    private void simulate(Spirit spirit, LocalPlayer player, ClientLevel level, double dt) {
        double maxSpeed = 7 * speed.get();
        double maxForce = 14 * speed.get();
        spirit.turnCooldown -= dt;
        if (spirit.leaving) {
            spirit.velocity = spirit.velocity.scale(Math.exp(-4 * dt));
            spirit.position = spirit.position.add(spirit.velocity.scale(dt));
            return;
        }
        Vec3 toGoal = spirit.waypoint.subtract(spirit.position);
        double distance = toGoal.length();
        if (distance < 1.5) {
            spirit.waypoint = pickPlace(player, level);
            toGoal = spirit.waypoint.subtract(spirit.position);
            distance = toGoal.length();
        }
        double wantSpeed = maxSpeed * Math.min(1, distance / 4);
        Vec3 desired = toGoal.normalize().scale(wantSpeed);
        Vec3 force = desired.subtract(spirit.velocity);

        spirit.wanderPhase += dt * (0.8 + 0.3 * Math.sin(spirit.seed));
        double w = spirit.wanderPhase + spirit.seed;
        force = force.add(new Vec3(Math.sin(w * 1.3), Math.sin(w * 0.9) * 0.5, Math.cos(w * 1.1)).scale(3.5));

        Vec3 velocity = spirit.velocity;
        double lookAhead = Math.max(1.5, velocity.length() * 0.6);
        if (spirit.steps++ % 2 == 0) {
            spirit.avoid = Vec3.ZERO;
            if (velocity.lengthSqr() > 1.0e-4) {
                BlockHitResult hit = level.clip(new ClipContext(spirit.position, spirit.position.add(velocity.normalize().scale(lookAhead)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() == HitResult.Type.BLOCK) {
                    Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
                    double gap = hit.getLocation().distanceTo(spirit.position);
                    if (gap < lookAhead * 0.45) {
                        turnAround(spirit, player, level, normal);
                        velocity = spirit.velocity;
                    } else {
                        double urgency = 1 - gap / lookAhead;
                        spirit.avoid = normal.scale(maxForce * 2.2 * urgency).add(0, maxForce * 0.8 * urgency, 0);
                    }
                }
            }
        }
        force = force.add(spirit.avoid);
        BlockPos below = BlockPos.containing(spirit.position.x, spirit.position.y - 1.2, spirit.position.z);
        if (!level.getBlockState(below).isAir() || !level.getFluidState(below).isEmpty()) force = force.add(0, maxForce * 0.9, 0);

        if (force.length() > maxForce) force = force.normalize().scale(maxForce);
        velocity = velocity.add(force.scale(dt));
        if (velocity.length() > maxSpeed) velocity = velocity.normalize().scale(maxSpeed);
        Vec3 next = spirit.position.add(velocity.scale(dt));
        BlockPos nextBlock = BlockPos.containing(next);
        if (!level.getBlockState(nextBlock).getCollisionShape(level, nextBlock).isEmpty()) {
            BlockHitResult hit = level.clip(new ClipContext(spirit.position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 normal = hit.getType() == HitResult.Type.BLOCK ? Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()) : new Vec3(0, 1, 0);
            spirit.velocity = velocity;
            turnAround(spirit, player, level, normal);
            return;
        }
        spirit.velocity = velocity;
        spirit.position = next;
    }

    private void turnAround(Spirit spirit, LocalPlayer player, ClientLevel level, Vec3 normal) {
        Vec3 velocity = spirit.velocity;
        double into = velocity.dot(normal);
        Vec3 bounced = velocity.subtract(normal.scale(2 * Math.min(0, into))).scale(0.85).add(normal.scale(1.2));
        spirit.velocity = bounced;
        spirit.avoid = Vec3.ZERO;
        if (spirit.turnCooldown > 0) return;
        spirit.turnCooldown = 0.6;
        Vec3 away = velocity.lengthSqr() > 1.0e-6 ? velocity.normalize().scale(-1).add(normal).normalize() : normal;
        spirit.waypoint = pickPlaceToward(player, level, spirit.position, away);
    }

    private static boolean inView(Vec3 camera, Vec3 at, Minecraft mc) {
        Vec3 look = Vec3.directionFromRotation(mc.gameRenderer.mainCamera().xRot(), mc.gameRenderer.mainCamera().yRot());
        Vec3 to = at.subtract(camera);
        double length = to.length();
        return length < 4 || to.dot(look) / length > -0.2;
    }

    private static float easeOutCubic(float t) {
        float u = 1 - t;
        return 1 - u * u * u;
    }

    private static float luminance(int color) {
        return (0.299f * ((color >> 16) & 255) + 0.587f * ((color >> 8) & 255) + 0.114f * (color & 255)) / 255f;
    }

    private void draw(World3D.Mesh light, World3D.Mesh body, Vec3 camera, Spirit spirit, double s, double time, boolean far) {
        Vec3[] points = spirit.tail.toArray(new Vec3[0]);
        int n = points.length;
        float shown = spirit.shown;
        float reel = spirit.leaving ? easeOutCubic(shown) : shown;
        int visible = (int) Math.ceil(n * reel);

        for (int i = 1; i < visible; i++) {
            long id = spirit.added - i;
            if (Math.floorMod(id, 3) == 2) continue;
            float f0 = 1 - (float) (i - 1) / n;
            float f1 = 1 - (float) i / n;
            double w0 = s * (0.18 + 0.82 * f0 * f0);
            double w1 = s * (0.18 + 0.82 * f1 * f1);
            int base0 = colorAt(spirit, (i - 1) / (double) n, time);
            int base1 = colorAt(spirit, i / (double) n, time);
            tapered(body, camera, points[i - 1], points[i], w0, w1, Color.multiplyAlpha(base0, 0.92f * f0 * shown), Color.multiplyAlpha(base1, 0.92f * f1 * shown));
            if (!far) tapered(light, camera, points[i - 1], points[i], w0 * 3.2, w1 * 3.2, Color.multiplyAlpha(base0, 0.12f * f0 * shown), Color.multiplyAlpha(base1, 0.12f * f1 * shown));
        }

        Vec3 head = spirit.position;
        int headColor = colorAt(spirit, 0, time);
        float breath = (float) (0.9 + 0.1 * Math.sin(time * 3 + spirit.seed));
        float headScale;
        if (spirit.leaving) {
            float p = 1 - shown;
            headScale = (float) ((1 + 0.9 * Math.sin(Math.PI * Math.min(1, p * 1.6))) * Math.sqrt(Math.max(0, 1 - p)));
        } else {
            headScale = easeOutCubic(shown);
        }
        if (headScale > 0.01f) {
            float bright = luminance(headColor);
            JapanFx.glow(light, camera, head, s * 6 * breath * headScale, Color.multiplyAlpha(headColor, 0.2f));
            JapanFx.glow(body, camera, head, s * 2.6 * headScale, Color.multiplyAlpha(headColor, 0.95f));
            JapanFx.glow(body, camera, head, s * 1.2 * headScale, Color.lerp(headColor, 0xFFFFFFFF, 0.45f * bright));
        }

        float transition = 1 - shown;
        if (transition > 0.01f && transition < 0.999f) {
            Vec3 forward = head.subtract(camera);
            if (forward.lengthSqr() < 1.0e-6) return;
            forward = forward.normalize();
            Vec3 right = forward.cross(new Vec3(0, 1, 0));
            if (right.lengthSqr() < 1.0e-6) right = new Vec3(1, 0, 0);
            right = right.normalize();
            Vec3 up = right.cross(forward).normalize();
            float travel = spirit.leaving ? easeOutCubic(transition) : 1 - easeOutCubic(1 - transition);
            float fade = spirit.leaving ? (float) Math.pow(1 - transition, 1.4) * Math.min(1, transition * 8) : (1 - transition) * Math.min(1, transition * 3);
            for (int k = 0; k < SPARKS; k++) {
                double angle = spirit.seed + k * Math.PI * 2 / SPARKS + travel * (spirit.leaving ? 2.6 : -2.6);
                double radius = s * (10 + 4 * Math.sin(spirit.seed + k * 1.7)) * travel;
                double depth = s * 3 * Math.sin(k * 2.3 + spirit.seed) * travel;
                Vec3 at = head.add(right.scale(Math.cos(angle) * radius)).add(up.scale(Math.sin(angle) * radius)).add(forward.scale(depth));
                int sparkColor = colorAt(spirit, k / (double) SPARKS, time);
                double sparkSize = s * (0.9 + 0.5 * Math.sin(k + spirit.seed)) * (1 - 0.5 * travel);
                JapanFx.glow(body, camera, at, sparkSize, Color.multiplyAlpha(sparkColor, 0.9f * fade));
                if (!far) JapanFx.glow(light, camera, at, sparkSize * 3, Color.multiplyAlpha(sparkColor, 0.25f * fade));
            }
        }
        if (shown > 0.01f) DynamicLights.add(head, headColor, 4.5f, 0.55f * shown);
    }

    private static void tapered(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 to, double widthFrom, double widthTo, int colorFrom, int colorTo) {
        Vec3 direction = to.subtract(from);
        if (direction.lengthSqr() < 1.0e-10) return;
        Vec3 side = direction.cross(camera.subtract(from.add(to).scale(0.5)));
        if (side.lengthSqr() < 1.0e-10) return;
        side = side.normalize();
        Vec3 a = side.scale(widthFrom / 2);
        Vec3 b = side.scale(widthTo / 2);
        mesh.quad(from.subtract(a), colorFrom, to.subtract(b), colorTo, to.add(b), colorTo, from.add(a), colorFrom);
    }
}
