package dev.features.visuals.esp;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.gfx.canvas.Renderer2D;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class TargetESP extends Module {
    private static final Identifier CORNER = Theme.texture("hud/target_corner");
    private static final int GHOSTS = 3;
    private static final int GHOST_TRAIL = 18;
    private static final int CRYSTALS = 6;
    private static final int RING_SEGMENTS = 72;
    private static final float OPEN_TIME = 0.5f;
    private static final float CLOSE_TIME = 0.45f;
    private static final float HOLD_TIME = 1.5f;
    private static final float FLASH_FADE = 3;
    private static final float FLASH_LIGHT = 0.5f;
    private static final int HIT_COLOR = 0xFFFF5A5A;
    private static final float HIT_TINT = 0.6f;
    private static final float HIT_RISE = 0.08f;
    private static final float HIT_FALL = 0.7f;
    private static final float PUSH_KICK = 6;
    private static final float PUSH_STIFFNESS = 260;
    private static final float PUSH_DAMPING = 16;
    private static final float PUSH_SPREAD = 0.5f;

    private final ModeSetting style = add(new ModeSetting("Style",
        "Corners: a turning frame on screen. Ghosts: souls with long trails circle the target. Crystals: glowing crystals orbit the body. Ring: a glowing ring runs up and down the body. Pentagram: a turning star circle under the feet. Chains: glowing chains wind around the body. Blackhole: a dark core with a swirling disc at the chest",
        "Corners", List.of("Corners", "Ghosts", "Crystals", "Ring", "Pentagram", "Chains", "Blackhole")));
    private final ModeSetting target = add(new ModeSetting("Target", "Combat: the target of AttackAura or TriggerBot. Any Hit: also whoever you hit last",
        "Combat", List.of("Combat", "Any Hit")));
    private final ModeSetting colorMode = add(new ModeSetting("Color Mode", "Theme: the accent of the menu. Static: one color. Gradient: two colors flowing around the target",
        "Theme", List.of("Theme", "Static", "Gradient")));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF).visibleWhen(() -> !colorMode.is("Theme")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFF9B6BFF).visibleWhen(() -> colorMode.is("Gradient")));
    private final NumberSetting size = add(new NumberSetting("Size", "", 0.5, 0.3, 2, 0.05));
    private final NumberSetting spin = add(new NumberSetting("Spin", "Degrees per second", 360, 0, 720, 5));

    private @Nullable LivingEntity locked;
    private float shown;
    private boolean leaving;
    private float flash;
    private float lostFor;
    private float sinceHit = Float.MAX_VALUE;
    private int lastHurtTime;
    private final Spring push = new Spring(0);
    private float angle;
    private Vec3 lastCenter = Vec3.ZERO;
    private Vec3 lastFeet = Vec3.ZERO;
    private float lastBodyHeight = 1.8f;
    private float lastBodyWidth = 0.6f;
    private float lastHeight = 40;
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    public TargetESP() {
        super("TargetESP", "Corners, ghosts, crystals or a ring around your target", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        locked = null;
        shown = 0;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        locked = null;
        shown = 0;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        locked = null;
        shown = 0;
    }

    private @Nullable LivingEntity currentTarget() {
        LivingEntity combat = CombatMemory.get().lockedTarget();
        if (combat != null || target.is("Combat")) return combat;
        return CombatMemory.get().target();
    }

    private int tint(float position, float time) {
        return switch (colorMode.get()) {
            case "Theme" -> Color.withAlpha(Theme.accentNow(), 255);
            case "Gradient" -> {
                float wave = 0.5f + 0.5f * (float) Math.sin(time * 2.2 + position * Math.PI * 2);
                yield Color.withAlpha(Color.lerp(color.getColor(), color2.getColor(), wave), 255);
            }
            default -> Color.withAlpha(color.getColor(), 255);
        };
    }

    private float hurt() {
        if (sinceHit < HIT_RISE) return smooth(sinceHit / HIT_RISE);
        return 1 - smooth((sinceHit - HIT_RISE) / HIT_FALL);
    }

    private static float smooth(float progress) {
        float clamped = Animation.clamp01(progress);
        return clamped * clamped * (3 - 2 * clamped);
    }

    private float time() {
        return (System.currentTimeMillis() - start) / 1000f;
    }

    private void update(float tickDelta) {
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;

        LivingEntity next = currentTarget();
        if (next != null && next != locked) {
            if (locked == null || leaving) shown = 0;
            locked = next;
            leaving = false;
            flash = 0;
            lostFor = 0;
            sinceHit = Float.MAX_VALUE;
            lastHurtTime = next.hurtTime;
            push.set(0);
        } else if (next != null) {
            lostFor = 0;
        } else if (locked != null && !leaving) {
            lostFor += delta;
            if (lostFor > HOLD_TIME || !locked.isAlive() || locked.isRemoved()) leaving = true;
        }
        if (locked == null) return;
        if (!leaving) {
            lastFeet = locked.getPosition(tickDelta);
            lastBodyHeight = locked.getBbHeight();
            lastBodyWidth = locked.getBbWidth();
            lastCenter = lastFeet.add(0, lastBodyHeight / 2, 0);
            float before = shown;
            shown = Math.min(1, shown + delta / OPEN_TIME);
            if (before < 1 && shown >= 1) flash = 1;
            if (locked.hurtTime > lastHurtTime) {
                sinceHit = 0;
                push.kick(PUSH_KICK);
            }
            lastHurtTime = locked.hurtTime;
        } else {
            shown = Math.max(0, shown - delta / CLOSE_TIME);
            if (shown <= 0) {
                locked = null;
                leaving = false;
                return;
            }
        }
        if (sinceHit < Float.MAX_VALUE) sinceHit += delta;
        push.update(0, delta, PUSH_STIFFNESS, PUSH_DAMPING);
        flash = Math.max(0, flash - delta * FLASH_FADE);
        angle += delta * spin.getFloat() * (1 + (1 - shown) * 2.5f);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        update(event.partialTicks);
        if (locked == null || style.is("Corners")) return;
        switch (style.get()) {
            case "Ghosts" -> drawGhosts(event.world);
            case "Crystals" -> drawCrystals(event.world);
            case "Ring" -> drawRing(event.world);
            case "Pentagram" -> drawPentagram(event.world);
            case "Chains" -> drawChains(event.world);
            case "Blackhole" -> drawBlackhole(event.world);
            default -> {
            }
        }
    }

    @EventHandler(priority = dev.core.event.bus.EventPriority.HIGHEST)
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gui.hud.isHidden() || locked == null || !style.is("Corners")) return;

        float[] center = Projector.toScreen(lastCenter);
        if (center == null) return;
        if (!leaving) {
            float[] top = Projector.toScreen(lastCenter.add(0, lastBodyHeight / 2, 0));
            if (top != null) lastHeight = Math.clamp(Math.abs(center[1] - top[1]) * 2, 16, 400);
        }
        drawCorners(event.renderer, center[0], center[1], lastHeight * size.getFloat() * 1.6f, hurt(), time());
    }

    private float alpha() {
        return leaving ? shown : Math.min(1, shown * 2.2f);
    }

    private float spread() {
        float away = leaving ? Animation.easeInBack(1 - shown) : 1 - easeOutBackSoft(shown);
        return away + push.get() * PUSH_SPREAD;
    }

    private void drawGhosts(World3D world) {
        Vec3 camera = world.camera();
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        float time = time();
        float hurt = hurt();
        float scale = size.getFloat() * 2;
        double radius = (lastBodyWidth * 0.9 + 0.25) * scale * (1 + spread() * 1.6) * (1 + hurt * 0.15);
        double speed = Math.toRadians(spin.get()) * 0.55;
        float alpha = alpha();

        for (int g = 0; g < GHOSTS; g++) {
            double phase = g * Math.PI * 2 / GHOSTS;
            Vec3[] trail = new Vec3[GHOST_TRAIL];
            for (int i = 0; i < GHOST_TRAIL; i++) {
                double t = time - i * 0.035;
                double a = Math.toRadians(angle) * 0.55 - i * 0.035 * speed + phase;
                double bob = Math.sin(t * 1.7 + phase * 1.3);
                double y = lastBodyHeight * (0.5 + 0.38 * bob);
                double r = radius * (1 + 0.12 * Math.sin(t * 2.3 + phase));
                trail[i] = lastFeet.add(Math.cos(a) * r, y, Math.sin(a) * r);
            }
            int c = hitTint(g / (float) GHOSTS, time);
            JapanFx.soul(light, camera, trail, 0.09 * scale, ColorFx.withAlpha(c, alpha));
        }
        light.submit();
    }

    private void drawCrystals(World3D world) {
        Vec3 camera = world.camera();
        World3D.Mesh surface = world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        float time = time();
        float hurt = hurt();
        float scale = size.getFloat() * 2;
        double radius = (lastBodyWidth * 0.85 + 0.3) * scale * (1 + spread() * 1.4) * (1 + hurt * 0.2);
        float alpha = alpha();
        double base = Math.toRadians(angle) * 0.4;

        for (int k = 0; k < CRYSTALS; k++) {
            double phase = k * Math.PI * 2 / CRYSTALS;
            double a = base + phase;
            double y = lastBodyHeight * (0.5 + 0.22 * Math.sin(time * 1.6 + phase * 2));
            Vec3 at = lastFeet.add(Math.cos(a) * radius, y, Math.sin(a) * radius);
            double tall = 0.2 * scale * (1 + hurt * 0.25);
            double wide = 0.075 * scale;
            double turn = time * 1.8 + phase;
            int c = hitTint(k / (float) CRYSTALS, time);
            crystal(surface, at, tall, wide, turn, c, alpha);
            JapanFx.glow(light, camera, at, tall * 1.8, ColorFx.withAlpha(JapanFx.saturate(c, 0.7f), 0.35f * alpha));
        }
        surface.submit();
        light.submit();
    }

    private static void crystal(World3D.Mesh mesh, Vec3 at, double tall, double wide, double turn, int color, float alpha) {
        Vec3 top = at.add(0, tall, 0);
        Vec3 bottom = at.add(0, -tall * 0.75, 0);
        Vec3[] ring = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2;
            ring[i] = at.add(Math.cos(a) * wide, 0, Math.sin(a) * wide);
        }
        Vec3 sun = new Vec3(0.35, 0.8, 0.45).normalize();
        for (int i = 0; i < 4; i++) {
            Vec3 p0 = ring[i];
            Vec3 p1 = ring[(i + 1) % 4];
            Vec3 normalUp = p1.subtract(top).cross(p0.subtract(top)).normalize();
            Vec3 normalDown = p0.subtract(bottom).cross(p1.subtract(bottom)).normalize();
            float lightUp = (float) (0.55 + 0.6 * Math.max(0, Math.abs(normalUp.dot(sun))));
            float lightDown = (float) (0.4 + 0.45 * Math.max(0, Math.abs(normalDown.dot(sun))));
            int tip = ColorFx.withAlpha(ColorFx.shade(Color.lerp(color, 0xFFFFFFFF, 0.55f), lightUp), alpha);
            int up = ColorFx.withAlpha(ColorFx.shade(color, lightUp), alpha * 0.92f);
            int down = ColorFx.withAlpha(ColorFx.shade(color, lightDown), alpha * 0.92f);
            int deep = ColorFx.withAlpha(ColorFx.shade(color, lightDown * 0.6f), alpha * 0.92f);
            mesh.triangle(top, tip, p0, up, p1, up);
            mesh.triangle(bottom, deep, p1, down, p0, down);
        }
    }

    private void drawRing(World3D world) {
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        float time = time();
        float hurt = hurt();
        float alpha = alpha();
        double radius = (lastBodyWidth * 0.75 + 0.15) * size.getFloat() * 2 * (1 + spread() * 1.2) * (1 + hurt * 0.12);
        double speed = 1.6 * Math.max(0.2, spin.get() / 360.0);
        double wave = Math.sin(time * speed);
        double y = lastBodyHeight * (0.5 + 0.48 * wave);
        double motion = Math.cos(time * speed);
        double tail = -Math.signum(motion) * Math.min(0.5, 0.15 + 0.4 * Math.abs(motion)) * lastBodyHeight * 0.6;
        Vec3 center = lastFeet.add(0, y, 0);
        double turn = Math.toRadians(angle) * 0.3;

        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = turn + Math.PI * 2 * i / RING_SEGMENTS;
            double a1 = turn + Math.PI * 2 * (i + 1) / RING_SEGMENTS;
            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));
            int c0 = hitTint(i / (float) RING_SEGMENTS, time);
            int c1 = hitTint((i + 1) / (float) RING_SEGMENTS, time);
            int solid0 = ColorFx.withAlpha(c0, alpha * 0.9f);
            int solid1 = ColorFx.withAlpha(c1, alpha * 0.9f);
            int clear0 = ColorFx.withAlpha(c0, 0);
            int clear1 = ColorFx.withAlpha(c1, 0);
            Vec3 p0 = center.add(d0.scale(radius));
            Vec3 p1 = center.add(d1.scale(radius));
            double band = 0.035;
            light.quad(p0.add(0, -band, 0), solid0, p1.add(0, -band, 0), solid1, p1.add(0, band, 0), solid1, p0.add(0, band, 0), solid0);
            int half0 = ColorFx.withAlpha(c0, alpha * 0.45f);
            int half1 = ColorFx.withAlpha(c1, alpha * 0.45f);
            light.quad(p0, half0, p1, half1, p1.add(0, tail, 0), clear1, p0.add(0, tail, 0), clear0);
            light.quad(p1, half1, p0, half0, p0.add(0, tail, 0), clear0, p1.add(0, tail, 0), clear1);
        }
        light.submit();
    }

    private int hitTint(float position, float time) {
        int base = tint(position, time);
        int lit = Color.lerp(base, Color.lerp(base, 0xFFFFFFFF, FLASH_LIGHT), flash);
        return Color.lerp(lit, HIT_COLOR, hurt() * HIT_TINT);
    }

    private static void flatLine(World3D.Mesh mesh, Vec3 a, Vec3 b, double width, int color) {
        Vec3 along = b.subtract(a);
        if (along.lengthSqr() < 1.0e-8) return;
        Vec3 outer = along.cross(JapanFx.UP).normalize().scale(width / 2 * 1.4);
        Vec3 inner = outer.scale(0.4);
        int clear = Color.withAlpha(color, 0);
        mesh.quad(a.subtract(inner), color, b.subtract(inner), color, b.add(inner), color, a.add(inner), color);
        mesh.quad(a.add(inner), color, b.add(inner), color, b.add(outer), clear, a.add(outer), clear);
        mesh.quad(a.subtract(outer), clear, b.subtract(outer), clear, b.subtract(inner), color, a.subtract(inner), color);
    }

    private void drawPentagram(World3D world) {
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        float time = time();
        float alpha = alpha();
        double radius = (lastBodyWidth * 1.1 + 0.45) * size.getFloat() * 2 * (1 + spread() * 1.3) * (1 + hurt() * 0.1);
        Vec3 center = lastFeet.add(0, 0.03, 0);
        double turn = Math.toRadians(angle) * 0.25;
        int segments = 64;
        for (int ring = 0; ring < 2; ring++) {
            double r = radius * (ring == 0 ? 1 : 0.86);
            for (int i = 0; i < segments; i++) {
                double a0 = Math.PI * 2 * i / segments;
                double a1 = Math.PI * 2 * (i + 1) / segments;
                int c = ColorFx.withAlpha(hitTint(i / (float) segments, time), alpha * (ring == 0 ? 0.95f : 0.6f));
                flatLine(light, center.add(Math.cos(a0) * r, 0, Math.sin(a0) * r), center.add(Math.cos(a1) * r, 0, Math.sin(a1) * r), ring == 0 ? 0.06 : 0.035, c);
            }
        }
        Vec3[] star = new Vec3[5];
        for (int i = 0; i < 5; i++) {
            double a = turn + Math.PI * 2 * i / 5;
            star[i] = center.add(Math.cos(a) * radius * 0.86, 0, Math.sin(a) * radius * 0.86);
        }
        for (int i = 0; i < 5; i++) {
            int c = ColorFx.withAlpha(hitTint(i / 5f, time), alpha);
            flatLine(light, star[i], star[(i + 2) % 5], 0.05, c);
        }
        for (int i = 0; i < 10; i++) {
            double a = -turn * 1.6 + Math.PI * 2 * i / 10;
            Vec3 at = center.add(Math.cos(a) * radius * 0.93, 0, Math.sin(a) * radius * 0.93);
            Vec3 tangent = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(0.05);
            Vec3 normal = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(0.035);
            int c = ColorFx.withAlpha(hitTint(i / 10f, time), alpha * 0.8f);
            flatLine(light, at.subtract(tangent), at.add(tangent), 0.025, c);
            flatLine(light, at.subtract(normal), at.add(normal), 0.025, c);
        }
        JapanFx.beam(light, center, lastBodyHeight * 0.9, radius * 0.86, ColorFx.withAlpha(hitTint(0, time), 0.16f * alpha), 32);
        light.submit();
    }

    private void drawChains(World3D world) {
        Vec3 camera = world.camera();
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        float time = time();
        float alpha = alpha();
        double scale = size.getFloat() * 2;
        double radius = (lastBodyWidth * 0.7 + 0.18) * scale * (1 + spread() * 1.5) * (1 + hurt() * 0.12);
        double turn = Math.toRadians(angle) * 0.35;
        int chains = 2;
        int links = 16;
        double linkLength = 0.13 * scale;
        double linkWidth = 0.055 * scale;
        for (int chain = 0; chain < chains; chain++) {
            double phase = Math.PI * chain;
            for (int l = 0; l < links; l++) {
                double u = (l + 0.5) / links;
                double a = turn + phase + u * Math.PI * 2 * 1.15;
                double y = lastBodyHeight * (0.08 + 0.84 * u) + 0.04 * Math.sin(time * 2 + l);
                Vec3 at = lastFeet.add(Math.cos(a) * radius, y, Math.sin(a) * radius);
                double spinRate = Math.PI * 2 * 1.15 * radius;
                Vec3 tangent = new Vec3(-Math.sin(a) * spinRate, lastBodyHeight * 0.84, Math.cos(a) * spinRate).normalize();
                Vec3 outward = new Vec3(Math.cos(a), 0, Math.sin(a));
                Vec3 side = (l & 1) == 0 ? outward : tangent.cross(outward).normalize();
                int c = ColorFx.withAlpha(hitTint((float) (u * 0.5 + chain * 0.5), time), alpha * 0.9f);
                link(light, camera, at, tangent.scale(linkLength / 2), side.scale(linkWidth / 2), c);
            }
        }
        light.submit();
    }

    private static void link(World3D.Mesh light, Vec3 camera, Vec3 at, Vec3 along, Vec3 across, int color) {
        int steps = 12;
        Vec3 previous = at.add(along);
        for (int i = 1; i <= steps; i++) {
            double a = Math.PI * 2 * i / steps;
            Vec3 point = at.add(along.scale(Math.cos(a))).add(across.scale(Math.sin(a)));
            JapanFx.streak(light, camera, previous, point, 0.022, color, color);
            previous = point;
        }
    }

    private void drawBlackhole(World3D world) {
        Vec3 camera = world.camera();
        World3D.Mesh surface = world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = world.mesh(World3D.Layer.GLOW);
        float time = time();
        float alpha = alpha();
        double scale = size.getFloat() * 2;
        double grow = (1 - spread()) * (1 + hurt() * 0.2);
        double core = 0.17 * scale * grow;
        double disc = (lastBodyWidth * 0.9 + 0.35) * scale * (1 + spread() * 1.2);
        Vec3 center = lastFeet.add(0, lastBodyHeight * 0.55, 0);
        Vec3[] axes = JapanFx.billboard(camera, center);

        JapanFx.disc(surface, center, axes[0], axes[1], core, ColorFx.withAlpha(0xFF000000, alpha), ColorFx.withAlpha(0xFF050008, alpha), 24);
        int ringColor = hitTint(0, time);
        billboardRing(light, center, axes, core * 1.02, core * 0.35, ColorFx.withAlpha(Color.lerp(ringColor, 0xFFFFFFFF, 0.4f), alpha), 40);
        JapanFx.glow(light, camera, center, core * 3.2, ColorFx.withAlpha(ringColor, 0.25f * alpha));

        double tilt = Math.toRadians(18);
        Vec3 planeA = new Vec3(1, 0, 0);
        Vec3 planeB = new Vec3(0, Math.sin(tilt), Math.cos(tilt));
        int sparks = 56;
        double turn = Math.toRadians(angle) * 0.6;
        for (int k = 0; k < sparks; k++) {
            double life = (time * 0.32 + k * 0.6180339) % 1.0;
            double r = core * 1.3 + (disc - core * 1.3) * (1 - life);
            double swirl = 1.6 / Math.max(r, 0.05);
            double a = turn + k * 2.39996 + life * swirl * 2.2;
            double back = a - 0.35 * (core * 2 / r + 0.3);
            Vec3 p = center.add(planeA.scale(Math.cos(a) * r)).add(planeB.scale(Math.sin(a) * r));
            double rb = r * 1.03;
            Vec3 q = center.add(planeA.scale(Math.cos(back) * rb)).add(planeB.scale(Math.sin(back) * rb));
            float fade = (float) (Math.sin(life * Math.PI)) * alpha;
            int c = Color.lerp(hitTint(k / (float) sparks, time), 0xFFFFFFFF, (float) life * 0.5f);
            JapanFx.streak(light, camera, q, p, 0.035 * scale, ColorFx.withAlpha(c, 0), ColorFx.withAlpha(c, 0.9f * fade));
        }
        surface.submit();
        light.submit();
    }

    private static void billboardRing(World3D.Mesh mesh, Vec3 center, Vec3[] axes, double radius, double width, int color, int segments) {
        int clear = Color.withAlpha(color, 0);
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            Vec3 d0 = axes[0].scale(Math.cos(a0)).add(axes[1].scale(Math.sin(a0)));
            Vec3 d1 = axes[0].scale(Math.cos(a1)).add(axes[1].scale(Math.sin(a1)));
            mesh.quad(center.add(d0.scale(radius)), color, center.add(d1.scale(radius)), color,
                center.add(d1.scale(radius + width)), clear, center.add(d0.scale(radius + width)), clear);
        }
    }

    private void drawCorners(Renderer2D r, float cx, float cy, float frame, float hurt, float time) {
        float spread = spread() * frame * 0.9f;
        float alpha = alpha();
        float half = frame / 2 * (1 + hurt * 0.08f);
        float corner = frame * 0.5f;

        r.push();
        r.rotate(angle, cx, cy);
        for (int i = 0; i < 4; i++) {
            int base = hitTint(i / 4f, time);
            r.push();
            r.rotate(i * 90, cx, cy);
            float x = cx - half - spread * 0.7071f;
            float y = cy - half - spread * 0.7071f;
            r.texture(CORNER, x, y, corner, corner, 0, Color.withAlpha(base, alpha));
            r.pop();
        }
        r.pop();
    }

    private static float easeOutBackSoft(float t) {
        float c = 1.2f;
        float u = t - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }
}
