package dev.features.visuals.self;

import dev.features.visuals.esp.Glow;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

public class Wings extends Module {
    private final ColorSetting feather = add(new ColorSetting("Feathers", "", 0xFFF2F0FF));
    private final ColorSetting glowColor = add(new ColorSetting("Glow", "", 0xFFB8C8FF));
    private final NumberSetting size = add(new NumberSetting("Size", "", 1, 0.5, 1.8, 0.05));
    private final NumberSetting flap = add(new NumberSetting("Flap", "How much they beat", 1, 0, 2, 0.05));
    private final BooleanSetting edges = add(new BooleanSetting("Glowing Edges", "Light along every feather", true));

    private static final int PRIMARIES = 11;
    private static final int COVERTS = 8;
    private final long start = System.currentTimeMillis();

    public Wings() {
        super("Wings", "Feathered angel wings that beat and glow", Category.RENDER);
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

        boolean airborne = !player.onGround() && !player.isInWater();
        double speed = Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);
        eased[0] += ((float) Math.min(1, speed / 0.28) - eased[0]) * 0.08f;
        float run = eased[0];
        float rate = airborne ? 7f : 2.2f;
        float amplitude = (airborne ? 0.55f : 0.12f) * flap.getFloat();
        float flapAngle = (float) Math.sin(time * rate) * amplitude - 0.1f;
        float spread = (float) Math.toRadians(28 + 35 * run);

        boolean crouch = player.getPose() == Pose.CROUCHING;
        double s = size.get() * player.getScale();
        Vec3 root = pose.point(0, crouch ? 1.15 : 1.32, -0.2);
        if (pose.character) {
            root = pose.back.add(up.scale(-0.086 * player.getScale())).add(back.scale(0.083 * player.getScale()));
        }
        if (player.isFallFlying()) {
            spread = (float) Math.toRadians(8);
            flapAngle = (float) Math.sin(time * 1.5) * 0.06f * flap.getFloat();
        }

        World3D.Mesh surface = event.world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        for (int side = -1; side <= 1; side += 2) {
            Vec3 outward = right.scale(side).scale(Math.cos(spread)).add(back.scale(Math.sin(spread))).normalize();
            Vec3 wingOut = outward.scale(Math.cos(flapAngle)).add(up.scale(Math.sin(flapAngle)));
            Vec3 wingUp = up.scale(Math.cos(flapAngle)).subtract(outward.scale(Math.sin(flapAngle)));
            Vec3 shoulder = root.add(right.scale(side * 0.1 * player.getScale()));
            drawWing(surface, light, event.world.camera(), shoulder, wingOut, wingUp, back, s, time + side);
        }
        surface.submit();
        light.submit();
    }

    private void drawWing(World3D.Mesh surface, World3D.Mesh light, Vec3 camera, Vec3 shoulder, Vec3 out, Vec3 up, Vec3 back, double s, float time) {
        double span = 1.15 * s;
        int base = Color.withAlpha(feather.getColor(), 255);
        int glow = Color.withAlpha(glowColor.getColor(), 255);
        Vec3 previousEdge = null;
        for (int i = 0; i <= PRIMARIES; i++) {
            double t = (double) i / PRIMARIES;
            Vec3 edge = edgePoint(shoulder, out, up, span, t);
            if (previousEdge != null && edges.isEnabled()) JapanFx.streak(light, camera, previousEdge, edge, 0.03 * s, Color.multiplyAlpha(glow, 0.7f), Color.multiplyAlpha(glow, 0.7f));
            previousEdge = edge;
            Vec3 dir = up.scale(-1).scale(1 - 0.55 * t).add(out.scale(0.25 + 0.85 * t)).add(back.scale(0.12)).normalize();
            double length = (0.32 + 0.6 * t + 0.08 * Math.sin(t * Math.PI)) * s;
            double width = (0.07 + 0.04 * Math.sin(t * Math.PI)) * s;
            float shade = (float) (0.88 + 0.12 * t);
            drawFeather(surface, light, camera, edge, dir, out, length, width, ColorFx.shade(base, shade), glow, s, 0.85f);
        }
        for (int i = 0; i <= COVERTS; i++) {
            double t = 0.05 + 0.85 * i / COVERTS;
            Vec3 edge = edgePoint(shoulder, out, up, span, t).add(up.scale(-0.03 * s)).add(back.scale(-0.015));
            Vec3 dir = up.scale(-1).add(out.scale(0.35 + 0.4 * t)).normalize();
            double length = (0.18 + 0.12 * t) * s;
            drawFeather(surface, light, camera, edge, dir, out, length, 0.075 * s, ColorFx.shade(base, 1.08f), glow, s, 0.95f);
        }
        JapanFx.glow(light, camera, edgePoint(shoulder, out, up, span, 0.55).add(up.scale(-0.35 * s)), 0.9 * s, Color.multiplyAlpha(glow, 0.12f));
    }

    private static Vec3 edgePoint(Vec3 shoulder, Vec3 out, Vec3 up, double span, double t) {
        double arch = Math.sin(Math.PI * Math.min(1, t * 1.25)) * 0.32 - Math.max(0, t - 0.8) * 0.6;
        return shoulder.add(out.scale(span * t)).add(up.scale(arch * span));
    }

    private void drawFeather(World3D.Mesh surface, World3D.Mesh light, Vec3 camera, Vec3 root, Vec3 dir, Vec3 out, double length, double width,
                             int color, int glow, double s, float alpha) {
        Vec3 side = dir.cross(out.cross(dir)).normalize();
        if (side.lengthSqr() < 1.0e-6) side = out;
        side = side.scale(width / 2);
        Vec3 wide = root.add(dir.scale(length * 0.35));
        Vec3 tip = root.add(dir.scale(length));
        Vec3 rootLeft = root.add(side.scale(0.4));
        Vec3 rootRight = root.subtract(side.scale(0.4));
        int c = Color.withAlpha(color, alpha);
        int tipColor = Color.withAlpha(Color.lerp(color, glow, 0.35f), alpha);
        surface.quad(rootLeft, c, wide.add(side), c, tip, tipColor, root, c);
        surface.quad(root, c, tip, tipColor, wide.subtract(side), c, rootRight, c);
        if (edges.isEnabled()) {
            int edge = Color.multiplyAlpha(glow, 0.55f);
            JapanFx.streak(light, camera, wide.add(side), tip, 0.012 * s, edge, Color.multiplyAlpha(glow, 0.9f));
            JapanFx.streak(light, camera, wide.subtract(side), tip, 0.012 * s, edge, Color.multiplyAlpha(glow, 0.9f));
        }
    }
}
