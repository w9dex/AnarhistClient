package dev.features.visuals.world;

import dev.core.event.game.WorldChangeEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.SakuraPetals;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class JumpCircles extends Module {
    private static final int SEGMENTS = 120;
    private static final int DRAPE_STEPS = 3;
    private static final double LIFT = 0.02;
    private static final int SUN_RED = 0xFFE8343F;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Japanese: a zen brush circle with petals. Standard: a bold glowing ring that bends the air at its edge",
        "Japanese", java.util.List.of("Japanese", "Standard")));
    private final NumberSetting thickness = add(new NumberSetting("Thickness", "How bold the ring is", 1, 0.4, 2.5, 0.05).visibleWhen(() -> mode.is("Standard")));
    private final BooleanSetting distortion = add(new BooleanSetting("Distortion", "The ring works like a heavy glass lens: magnifies inside, tears the picture at its edge and drags the outside in", true).visibleWhen(() -> mode.is("Standard")));
    private final NumberSetting distortionStrength = add(new NumberSetting("Distortion Strength", "How hard the lens bends the picture", 1.5, 0.2, 2, 0.05)
        .visibleWhen(() -> mode.is("Standard") && distortion.isEnabled()));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow",
        "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFF0F5).visibleWhen(() -> style.is("Gradient")));
    private final NumberSetting size = add(new NumberSetting("Size", "How wide the circle grows", 1.2, 0.5, 3, 0.1));
    private final NumberSetting duration = add(new NumberSetting("Duration", "How long a circle lasts, in seconds", 1.4, 0.5, 4, 0.1));
    private final BooleanSetting sun = add(new BooleanSetting("Rising Sun", "A red sun flashes in the middle of the circle", true).visibleWhen(() -> mode.is("Japanese")));
    private final BooleanSetting ripple = add(new BooleanSetting("Ripple", "A thin ring of light runs outwards", true).visibleWhen(() -> mode.is("Japanese")));
    private final BooleanSetting petals = add(new BooleanSetting("Petals", "Cherry blossom petals fly up and fall", true).visibleWhen(() -> mode.is("Japanese")));
    private final NumberSetting petalCount = add(new NumberSetting("Petal Count", "", 14, 4, 40, 1).visibleWhen(petals::isEnabled));
    private final BooleanSetting others = add(new BooleanSetting("Others", "Circles under other players too", false));

    private record Circle(Vec3 center, long start, long seed, Map<Long, Double> ground) {
    }

    private final class Drape {
        final World3D.Mesh mesh;
        Circle circle;
        float settle;

        Drape(World3D.Mesh mesh) {
            this.mesh = mesh;
        }

        Vec3 map(Vec3 p) {
            double base = circle.center.y;
            double ground = ground(circle, p.x, p.z);
            double y = Double.isNaN(ground) ? base : base + (ground - base) * settle;
            return new Vec3(p.x, y + (p.y - base), p.z);
        }

        void quad(Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc, Vec3 d, int cd) {
            for (int i = 0; i < DRAPE_STEPS; i++) {
                double u0 = i / (double) DRAPE_STEPS, u1 = (i + 1) / (double) DRAPE_STEPS;
                for (int j = 0; j < DRAPE_STEPS; j++) {
                    double v0 = j / (double) DRAPE_STEPS, v1 = (j + 1) / (double) DRAPE_STEPS;
                    mesh.quad(map(blend(a, b, c, d, u0, v0)), blend(ca, cb, cc, cd, u0, v0),
                        map(blend(a, b, c, d, u1, v0)), blend(ca, cb, cc, cd, u1, v0),
                        map(blend(a, b, c, d, u1, v1)), blend(ca, cb, cc, cd, u1, v1),
                        map(blend(a, b, c, d, u0, v1)), blend(ca, cb, cc, cd, u0, v1));
                }
            }
        }

        private static Vec3 blend(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double u, double v) {
            return a.lerp(b, u).lerp(d.lerp(c, u), v);
        }

        private static int blend(int a, int b, int c, int d, double u, double v) {
            return Color.lerp(Color.lerp(a, b, (float) u), Color.lerp(d, c, (float) u), (float) v);
        }

        void triangle(Vec3 a, int ca, Vec3 b, int cb, Vec3 c, int cc) {
            mesh.triangle(map(a), ca, map(b), cb, map(c), cc);
        }
    }

    private double ground(Circle circle, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        long key = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
        Double cached = circle.ground.get(key);
        if (cached != null) return cached;
        Minecraft mc = Minecraft.getInstance();
        double result = Double.NaN;
        if (mc.level != null) {
            double base = circle.center.y;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int y = (int) Math.floor(base + 1.0); y >= (int) Math.floor(base - 2.0); y--) {
                pos.set(bx, y, bz);
                VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
                if (shape.isEmpty()) continue;
                double top = y + shape.max(Direction.Axis.Y);
                if (top <= base + 1.05) result = top;
                break;
            }
        }
        circle.ground.put(key, result);
        return result;
    }

    private final List<Circle> circles = new ArrayList<>();
    private final Map<UUID, Boolean> onGround = new HashMap<>();
    private final Map<UUID, Double> groundY = new HashMap<>();
    private final SakuraPetals sakura = new SakuraPetals();
    private final long start = System.currentTimeMillis();

    public JumpCircles() {
        super("JumpCircles", "A zen brush circle with petals under every jump", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        circles.clear();
        onGround.clear();
        groundY.clear();
        sakura.clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        for (AbstractClientPlayer player : mc.level.players()) {
            if (player != mc.player && !others.isEnabled()) continue;
            boolean grounded = player.onGround();
            Boolean was = onGround.put(player.getUUID(), grounded);
            if (grounded) groundY.put(player.getUUID(), player.getY());
            if (was != null && was && !grounded && player.getDeltaMovement().y > 0.1 && !player.isSpectator()) {
                Double stood = groundY.get(player.getUUID());
                Vec3 feet = new Vec3(player.getX(), stood != null ? stood : player.yo, player.getZ());
                circles.add(new Circle(feet, System.currentTimeMillis(), ThreadLocalRandom.current().nextLong(), new HashMap<>()));
                if (mode.is("Standard")) {
                    if (distortion.isEnabled()) dev.gfx.world.RippleFx.get().ground(feet.add(0, LIFT, 0), 0.15 * size.get(), size.get(),
                        duration.getFloat(), 1, t -> easeOutBack(Math.min(1, (float) t * 1.6f)), distortionStrength.getFloat());
                } else if (petals.isEnabled()) {
                    sakura.burst(feet.add(0, 0.15, 0), petalCount.getInt(), 1.6 * size.get(), feet.y);
                }
            }
        }
        if (circles.size() > 40) circles.removeFirst();
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        long now = System.currentTimeMillis();
        long life = (long) (duration.get() * 1000);
        circles.removeIf(circle -> now - circle.start > life);
        float time = (now - start) / 1000f;

        World3D.Mesh inkMesh = event.world.mesh(World3D.Layer.FILL);
        World3D.Mesh lightMesh = event.world.mesh(World3D.Layer.GLOW);
        Drape ink = new Drape(inkMesh);
        Drape light = new Drape(lightMesh);
        for (Circle circle : circles) {
            float t = (now - circle.start) / (float) life;
            float settle = easeOut(Math.min(1, t * 4));
            ink.circle = light.circle = circle;
            ink.settle = light.settle = settle;
            if (mode.is("Standard")) drawStandard(light, circle, t, time);
            else drawCircle(ink, light, circle, t, time);
        }
        inkMesh.submit();
        lightMesh.submit();

        int tint = style.is("Sakura") ? 0 : ColorFx.color(style, color, color2, 0.5f, time);
        sakura.render(event.world, tint, style.is("Sakura") ? 0 : 0.45f);
    }

    private void drawStandard(Drape light, Circle circle, float t, float time) {
        Vec3 center = circle.center.add(0, LIFT, 0);
        float open = easeOutBack(Math.min(1, t * 1.6f));
        double radius = size.get() * (0.15 + 0.85 * open);
        double band = 0.16 * thickness.get() * (1 - 0.55 * t);
        float alpha = t < 0.15f ? t / 0.15f : (float) Math.pow(1 - (t - 0.15f) / 0.85f, 1.6);
        int base = Color.withAlpha(ColorFx.color(style, color, color2, 0.3f, time), 255);
        int bright = Color.lerp(base, 0xFFFFFFFF, 0.45f);
        ringBand(light, center, radius, band * 3.2, Color.withAlpha(base, 0), Color.withAlpha(base, 0.35f * alpha), Color.withAlpha(base, 0));
        ringBand(light, center, radius, band, Color.withAlpha(base, 0.2f * alpha), Color.withAlpha(bright, 0.95f * alpha), Color.withAlpha(base, 0.2f * alpha));
        float echoT = Math.max(0, t - 0.12f);
        if (echoT > 0) {
            float echoOpen = easeOutBack(Math.min(1, echoT * 1.6f));
            double echoRadius = size.get() * (0.1 + 0.7 * echoOpen);
            ringBand(light, center, echoRadius, band * 0.6, Color.withAlpha(base, 0), Color.withAlpha(base, 0.45f * alpha), Color.withAlpha(base, 0));
        }
        if (t < 0.4f) {
            float flash = 1 - t / 0.4f;
            softDisc(light, center, radius * 0.9, Color.withAlpha(base, 0.18f * flash), Color.withAlpha(base, 0), 40);
        }
    }

    private static float easeOutBack(float t) {
        float c = 1.4f;
        float u = t - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }

    private static void ringBand(Drape mesh, Vec3 center, double radius, double width, int inner, int middle, int outer) {
        int segments = 72;
        double in = Math.max(0, radius - width / 2);
        double out = radius + width / 2;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            mesh.quad(center.add(d0.scale(in)), inner, center.add(d1.scale(in)), inner, center.add(d1.scale(radius)), middle, center.add(d0.scale(radius)), middle);
            mesh.quad(center.add(d0.scale(radius)), middle, center.add(d1.scale(radius)), middle, center.add(d1.scale(out)), outer, center.add(d0.scale(out)), outer);
        }
    }

    private void drawCircle(Drape ink, Drape light, Circle circle, float t, float time) {
        Vec3 center = circle.center.add(0, LIFT, 0);
        float fade = t < 0.65f ? 1 : 1 - easeInOut((t - 0.65f) / 0.35f);
        double maxRadius = size.get();
        double radius = maxRadius * (0.3 + 0.7 * easeOut(Math.min(1, t * 1.6f)));

        float drawn = easeOut(Math.min(1, t / 0.45f));
        double startAngle = (circle.seed % 360) * Math.PI / 180;
        double sweep = Math.PI * 2 * 0.92 * drawn;
        int steps = Math.max(2, (int) (SEGMENTS * 0.92 * drawn));
        double width = maxRadius * 0.14;

        Vec3 previousOuter = null;
        Vec3 previousInner = null;
        int previousColor = 0;
        for (int i = 0; i <= steps; i++) {
            float along = (float) i / steps;
            double angle = startAngle + sweep * along;
            double pressure = (0.35 + 0.65 * Math.pow(1 - along, 0.6)) * (0.85 + 0.15 * Math.sin(along * 23 + circle.seed));
            double thick = width * pressure;
            double wander = Math.sin(along * 7 + circle.seed * 0.1) * maxRadius * 0.015;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            Vec3 outer = center.add(cos * (radius + wander + thick / 2), 0, sin * (radius + wander + thick / 2));
            Vec3 inner = center.add(cos * (radius + wander - thick / 2), 0, sin * (radius + wander - thick / 2));

            double dry = along > 0.6 ? 0.55 + 0.45 * Math.abs(Math.sin(along * 90 + circle.seed)) : 1;
            int base = ColorFx.color(style, color, color2, along, time);
            int strokeColor = ColorFx.withAlpha(base, (float) (0.85 * fade * dry));

            if (previousOuter != null) {
                ink.quad(previousInner, previousColor, inner, strokeColor, outer, strokeColor, previousOuter, previousColor);
                light.quad(previousInner, ColorFx.withAlpha(previousColor, 0.25f * fade), inner, ColorFx.withAlpha(strokeColor, 0.25f * fade),
                    outer, ColorFx.withAlpha(strokeColor, 0.25f * fade), previousOuter, ColorFx.withAlpha(previousColor, 0.25f * fade));
            }
            previousOuter = outer;
            previousInner = inner;
            previousColor = strokeColor;
        }

        double dropAngle = startAngle;
        Vec3 drop = center.add(Math.cos(dropAngle) * radius, 0, Math.sin(dropAngle) * radius);
        disc(ink, drop, width * 0.75, ColorFx.withAlpha(ColorFx.color(style, color, color2, 0, time), 0.9f * fade), 16);

        if (ripple.isEnabled()) {
            double rippleRadius = maxRadius * (0.2 + 1.3 * easeOut(t));
            float rippleAlpha = (1 - t) * (1 - t) * 0.7f;
            ring(light, center.add(0, 0.002, 0), rippleRadius, maxRadius * 0.025, ColorFx.withAlpha(ColorFx.color(style, color, color2, 0.3f, time), rippleAlpha), 72);
        }

        if (sun.isEnabled()) {
            float flash = t < 0.12f ? easeOut(t / 0.12f) : 1 - easeInOut(Math.min(1, (t - 0.12f) / 0.5f));
            if (flash > 0.01f) {
                double sunRadius = maxRadius * (0.18 + 0.08 * flash);
                disc(light, center.add(0, 0.004, 0), sunRadius, ColorFx.withAlpha(SUN_RED, 0.8f * flash), 40);
                ring(light, center.add(0, 0.004, 0), sunRadius * 1.6, sunRadius * 0.9, ColorFx.withAlpha(SUN_RED, 0.25f * flash), 40);
            }
        }
    }

    private static void softDisc(Drape mesh, Vec3 center, double radius, int inner, int outer, int segments) {
        int rings = 4;
        for (int r = 0; r < rings; r++) {
            double r0 = radius * r / rings, r1 = radius * (r + 1) / rings;
            int c0 = Color.lerp(inner, outer, r / (float) rings), c1 = Color.lerp(inner, outer, (r + 1) / (float) rings);
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
                mesh.quad(center.add(Math.cos(a0) * r0, 0, Math.sin(a0) * r0), c0, center.add(Math.cos(a1) * r0, 0, Math.sin(a1) * r0), c0,
                    center.add(Math.cos(a1) * r1, 0, Math.sin(a1) * r1), c1, center.add(Math.cos(a0) * r1, 0, Math.sin(a0) * r1), c1);
            }
        }
    }

    private static void disc(Drape mesh, Vec3 center, double radius, int color, int segments) {
        int clear = Color.withAlpha(color, 0);
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            Vec3 p0 = center.add(Math.cos(a0) * radius, 0, Math.sin(a0) * radius);
            Vec3 p1 = center.add(Math.cos(a1) * radius, 0, Math.sin(a1) * radius);
            mesh.triangle(center, color, p0, Color.lerp(color, clear, 0.15f), p1, Color.lerp(color, clear, 0.15f));
        }
    }

    private static void ring(Drape mesh, Vec3 center, double radius, double width, int color, int segments) {
        int clear = Color.withAlpha(color, 0);
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            Vec3 mid0 = center.add(c0 * radius, 0, s0 * radius);
            Vec3 mid1 = center.add(c1 * radius, 0, s1 * radius);
            Vec3 out0 = center.add(c0 * (radius + width), 0, s0 * (radius + width));
            Vec3 out1 = center.add(c1 * (radius + width), 0, s1 * (radius + width));
            Vec3 in0 = center.add(c0 * (radius - width), 0, s0 * (radius - width));
            Vec3 in1 = center.add(c1 * (radius - width), 0, s1 * (radius - width));
            mesh.quad(in0, clear, in1, clear, mid1, color, mid0, color);
            mesh.quad(mid0, color, mid1, color, out1, clear, out0, clear);
        }
    }

    private static float easeOut(float t) {
        float u = 1 - Math.clamp(t, 0, 1);
        return 1 - u * u * u;
    }

    private static float easeInOut(float t) {
        t = Math.clamp(t, 0, 1);
        return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
    }
}
