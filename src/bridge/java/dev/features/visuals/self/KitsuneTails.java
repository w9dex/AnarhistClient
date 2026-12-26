package dev.features.visuals.self;

import dev.features.visuals.world.DynamicLights;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class KitsuneTails extends Module {
    private final ModeSetting fur = add(new ModeSetting("Fur", "Kitsune: golden with white tips. Shiro: white with pink tips. Kuro: black with violet tips. Custom: your colors",
        "Kitsune", List.of("Kitsune", "Shiro", "Kuro", "Custom")));
    private final ColorSetting body = add(new ColorSetting("Body", "", 0xFFF2A24A).visibleWhen(() -> fur.is("Custom")));
    private final ColorSetting tip = add(new ColorSetting("Tip", "", 0xFFFFFFFF).visibleWhen(() -> fur.is("Custom")));
    private final NumberSetting count = add(new NumberSetting("Tails", "", 9, 1, 9, 1));
    private final NumberSetting length = add(new NumberSetting("Length", "", 1.1, 0.5, 2, 0.05));
    private final NumberSetting fluff = add(new NumberSetting("Fluff", "How full the tails are", 1, 0.5, 1.8, 0.05));
    private final NumberSetting sway = add(new NumberSetting("Sway", "", 1, 0, 2, 0.05));
    private final BooleanSetting foxfire = add(new BooleanSetting("Foxfire", "Little kitsune-bi flames on the tips", true));

    private static final int SEGMENTS = 18;
    private static final int SIDES = 10;
    private final long start = System.currentTimeMillis();

    public KitsuneTails() {
        super("KitsuneTails", "Fox tails behind you", Category.RENDER);
    }

    private int bodyColor() {
        return switch (fur.get()) {
            case "Shiro" -> 0xFFF7F3F0;
            case "Kuro" -> 0xFF26222A;
            case "Custom" -> body.getColor();
            default -> 0xFFF0A048;
        };
    }

    private int tipColor() {
        return switch (fur.get()) {
            case "Shiro" -> 0xFFFFB3C9;
            case "Kuro" -> 0xFFB98CFF;
            case "Custom" -> tip.getColor();
            default -> 0xFFFFFCF6;
        };
    }

    private int fireColor() {
        return switch (fur.get()) {
            case "Shiro" -> 0xFFFF8FB4;
            case "Kuro" -> 0xFFA070FF;
            default -> 0xFF6FC8FF;
        };
    }

    private final java.util.Map<Integer, float[]> motion = new java.util.HashMap<>();

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self == null) return;
        if (motion.size() > 64) motion.clear();
        if (!mc.options.getCameraType().isFirstPerson()) draw(event, self);
        for (net.minecraft.world.entity.player.Player friend : dev.features.combat.FriendsModule.visualFriends()) draw(event, friend);
    }

    private void draw(WorldRenderEvent event, net.minecraft.world.entity.player.Player player) {
        if (player.isInvisible() || player.isSpectator()) return;
        float[] eased = motion.computeIfAbsent(player.getId(), id -> new float[1]);
        float partial = event.partialTicks;
        float time = (System.currentTimeMillis() - start) / 1000f;

        dev.gfx.world.BodyPose pose = dev.gfx.world.BodyPose.of(player, partial);
        Vec3 back = pose.forward.scale(-1);
        Vec3 right = pose.right;
        Vec3 up = pose.up;

        Vec3 motion = player.getDeltaMovement();
        float speed = (float) Math.min(1, Math.hypot(motion.x, motion.z) / 0.28);
        eased[0] += (speed - eased[0]) * 0.08f;
        float run = eased[0];

        boolean crouch = player.getPose() == Pose.CROUCHING;
        Vec3 base = pose.point(0, crouch ? 0.76 : 0.85, crouch ? -0.3 : -0.17);
        if (pose.character) {
            base = pose.lowerBack.add(up.scale(0.147 * player.getScale())).add(back.scale(0.053 * player.getScale()));
        }

        World3D.Mesh surface = event.world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        int n = count.getInt();
        double spread = Math.toRadians(n == 1 ? 0 : 30 + 13 * n);
        double len = length.get();
        int bodyColor = bodyColor();
        int tipColor = tipColor();
        for (int k = 0; k < n; k++) {
            double fan = n == 1 ? 0 : (k / (double) (n - 1) - 0.5) * spread;
            double centrality = 1 - Math.abs(fan) / Math.max(spread / 2, 1.0e-3) * 0.25;
            double phase = k * 1.37;
            Vec3[] spine = new Vec3[SEGMENTS + 1];
            for (int i = 0; i <= SEGMENTS; i++) {
                double s = (double) i / SEGMENTS;
                double l = len * centrality;
                double wave = Math.sin(time * 1.7 + phase - s * 2.6) * 0.16 * sway.get() * s;
                double lift = Math.sin(time * 1.1 + phase * 0.7 - s * 1.8) * 0.06 * sway.get() * s;
                double rise = (s * s * 0.95 - 0.12 * s) * (1 - 0.55 * run);
                double reach = s * 0.55 * (1 + 0.45 * run);
                Vec3 side = right.scale(Math.sin(fan));
                Vec3 lean = up.scale(Math.cos(fan));
                spine[i] = base
                    .add(back.scale(reach * l))
                    .add(lean.scale(rise * l))
                    .add(side.scale((0.5 * s + 0.15 * s * s) * l))
                    .add(right.scale(wave * l))
                    .add(up.scale(lift * l));
            }
            drawTail(surface, light, camera, spine, len * 0.075 * fluff.get(), bodyColor, tipColor);
            if (foxfire.isEnabled()) {
                float flicker = (float) (0.75 + 0.25 * Math.sin(time * 9 + phase * 3));
                Vec3 tipPos = spine[SEGMENTS].add(up.scale(0.05));
                int fire = fireColor();
                JapanFx.glow(light, camera, tipPos.add(0, 0.05 * Math.sin(time * 3 + phase), 0), 0.16 * flicker, Color.withAlpha(fire, 0.55f));
                JapanFx.glow(light, camera, tipPos, 0.06, Color.withAlpha(0xFFFFFFFF, 0.6f * flicker));
                DynamicLights.add(tipPos, fire, 3.5f, 0.6f * flicker);
            }
        }
        surface.submit();
        light.submit();
    }

    private static void drawTail(World3D.Mesh surface, World3D.Mesh light, Vec3 camera, Vec3[] spine, double radius, int bodyColor, int tipColor) {
        int count = spine.length;
        Vec3[][] rings = new Vec3[count][SIDES];
        Vec3[][] normals = new Vec3[count][SIDES];
        Vec3 reference = JapanFx.UP;
        for (int i = 0; i < count; i++) {
            Vec3 tangent = (i < count - 1 ? spine[i + 1].subtract(spine[i]) : spine[i].subtract(spine[i - 1])).normalize();
            Vec3 normal = reference.subtract(tangent.scale(reference.dot(tangent)));
            if (normal.lengthSqr() < 1.0e-6) normal = new Vec3(1, 0, 0);
            normal = normal.normalize();
            Vec3 binormal = tangent.cross(normal).normalize();
            reference = normal;
            double s = (double) i / (count - 1);
            double profile = Math.pow(Math.sin(Math.PI * Math.min(1, 0.12 + s * 0.95)), 0.7) * (0.45 + 0.9 * Math.sin(Math.PI * Math.min(1, s * 0.85)));
            double r = Math.max(0.004, radius * profile);
            for (int j = 0; j < SIDES; j++) {
                double a = Math.PI * 2 * j / SIDES;
                Vec3 dir = normal.scale(Math.cos(a)).add(binormal.scale(Math.sin(a)));
                normals[i][j] = dir;
                rings[i][j] = spine[i].add(dir.scale(r));
            }
        }
        for (int i = 0; i < count - 1; i++) {
            double s0 = (double) i / (count - 1);
            double s1 = (double) (i + 1) / (count - 1);
            for (int j = 0; j < SIDES; j++) {
                int j1 = (j + 1) % SIDES;
                surface.quad(
                    rings[i][j], shade(bodyColor, tipColor, s0, normals[i][j]),
                    rings[i + 1][j], shade(bodyColor, tipColor, s1, normals[i + 1][j]),
                    rings[i + 1][j1], shade(bodyColor, tipColor, s1, normals[i + 1][j1]),
                    rings[i][j1], shade(bodyColor, tipColor, s0, normals[i][j1]));
            }
        }
        for (int i = 2; i < count; i += 2) {
            double s = (double) i / (count - 1);
            int c = furColor(bodyColor, tipColor, s);
            JapanFx.glow(light, camera, spine[i], radius * 2.6 * Math.sin(Math.PI * Math.min(1, s * 0.9)), Color.withAlpha(c, 0.12f));
        }
    }

    private static int furColor(int bodyColor, int tipColor, double s) {
        float t = (float) Math.clamp((s - 0.68) / 0.22, 0, 1);
        return Color.lerp(bodyColor, tipColor, t * t * (3 - 2 * t));
    }

    private static int shade(int bodyColor, int tipColor, double s, Vec3 normal) {
        int c = furColor(bodyColor, tipColor, s);
        float lit = (float) (0.62 + 0.38 * Math.max(0, normal.y));
        lit *= (float) (0.85 + 0.15 * Math.min(1, s * 3));
        return Color.withAlpha(Color.rgba(
            Math.min(1, Color.red(c) / 255f * lit), Math.min(1, Color.green(c) / 255f * lit), Math.min(1, Color.blue(c) / 255f * lit), 1), 255);
    }
}
