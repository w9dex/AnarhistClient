package dev.features.visuals.self;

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
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.game.combat.CombatMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Afterimage extends Module {
    private final ModeSetting who = add(new ModeSetting("Who", "Whose afterimages are drawn", "Self", List.of("Self", "Target", "Players")));
    private final ModeSetting style = add(new ModeSetting("Color", "How the copies are colored", "Russia", ColorFx.STYLES));
    private final ColorSetting first = add(new ColorSetting("First", "The first color", 0xFF8FD8FF));
    private final ColorSetting second = add(new ColorSetting("Second", "The second color", 0xFFE070FF));
    private final NumberSetting count = add(new NumberSetting("Copies", "How many copies trail behind", 6, 2, 14, 1));
    private final NumberSetting minSpeed = add(new NumberSetting("Min Speed", "How fast one must move to leave copies, blocks per second", 7, 0, 30, 0.5));
    private final NumberSetting lifetime = add(new NumberSetting("Lifetime", "How long a copy stays, in seconds", 0.45, 0.1, 1.5, 0.05));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "How strong the copies are", 0.55, 0.1, 1, 0.05));
    private final BooleanSetting onlyThirdPerson = add(new BooleanSetting("Only F5", "Your own copies only in third person", true));

    private record Pose(Vec3 position, float bodyYaw, float headYaw, float pitch, float limb, float limbAmount, boolean flying,
                        boolean crouching, float height, long time) {
    }

    private final Map<Integer, Deque<Pose>> trails = new HashMap<>();
    private int tickCounter;

    public Afterimage() {
        super("Afterimage", "Glowing copies of the body trail behind when moving fast", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        trails.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        boolean take = ++tickCounter % 2 == 0;
        for (Player player : mc.level.players()) {
            boolean wanted = switch (who.get()) {
                case "Self" -> player == mc.player;
                case "Target" -> player == CombatMemory.get().lockedTarget() || player == mc.player;
                default -> true;
            };
            if (!wanted || player.distanceToSqr(mc.player) > 96 * 96) continue;
            Deque<Pose> trail = trails.computeIfAbsent(player.getId(), id -> new ArrayDeque<>());
            Vec3 motion = player.position().subtract(player.xo, player.yo, player.zo);
            double speed = motion.length() * 20;
            if (take && speed >= minSpeed.get()) {
                trail.addLast(new Pose(player.position(), player.yBodyRot, player.getYHeadRot(), player.getXRot(),
                    player.walkAnimation.position(), player.walkAnimation.speed(), player.isFallFlying(), player.isCrouching(),
                    player.getBbHeight(), now));
                while (trail.size() > count.getInt()) trail.removeFirst();
            }
        }
        trails.entrySet().removeIf(e -> mc.level.getEntity(e.getKey()) == null);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || trails.isEmpty()) return;
        long now = System.currentTimeMillis();
        double life = lifetime.get() * 1000;
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        boolean empty = true;
        for (Map.Entry<Integer, Deque<Pose>> entry : trails.entrySet()) {
            Deque<Pose> trail = entry.getValue();
            trail.removeIf(p -> now - p.time > life);
            Entity entity = mc.level.getEntity(entry.getKey());
            if (entity == mc.player && onlyThirdPerson.isEnabled() && mc.options.getCameraType().isFirstPerson()) continue;
            int index = 0;
            int size = trail.size();
            for (Pose pose : trail) {
                float age = (float) ((now - pose.time) / life);
                float order = size <= 1 ? 1 : index / (float) (size - 1);
                int color = ColorFx.color(style, first, second, order, now / 1000f);
                float alpha = opacity.getFloat() * (1 - age) * (0.35f + 0.65f * order);
                figure(glow, pose, Color.withAlpha(color, 255), alpha);
                index++;
                empty = false;
            }
        }
        if (!empty) glow.submit();
    }

    private static void figure(World3D.Mesh mesh, Pose pose, int color, float alpha) {
        double scale = pose.height / 1.8;
        if (pose.flying) scale = 1;
        double yaw = Math.toRadians(pose.bodyYaw);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        if (pose.flying) {
            double pitch = Math.toRadians(pose.pitch);
            double lookYaw = Math.toRadians(pose.headYaw);
            Vec3 look = new Vec3(-Math.sin(lookYaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(lookYaw) * Math.cos(pitch));
            Vec3 right = look.cross(new Vec3(0, 1, 0)).normalize();
            up = look;
            forward = up.cross(right).normalize();
        }
        Vec3 right = forward.cross(up).normalize();
        Vec3 base = pose.position;
        if (pose.flying) base = base.subtract(up.scale(0.9));
        if (pose.crouching) base = base.add(0, -0.1, 0);
        int fill = Color.multiplyAlpha(color, alpha * 0.55f);
        int core = Color.multiplyAlpha(0xFFFFFFFF, alpha * 0.25f);
        double swing = Math.cos(pose.limb * 0.6662) * 1.2 * Math.min(pose.limbAmount, 1);

        limb(mesh, base.add(up.scale(0.75 * scale)).add(right.scale(0.125 * scale)), up, forward, right, swing, 0.75 * scale, 0.125 * scale, fill);
        limb(mesh, base.add(up.scale(0.75 * scale)).add(right.scale(-0.125 * scale)), up, forward, right, -swing, 0.75 * scale, 0.125 * scale, fill);
        JapanFx.box(mesh, base.add(up.scale(1.125 * scale)), right.scale(0.25 * scale), up.scale(0.375 * scale), forward.scale(0.125 * scale), fill);
        JapanFx.box(mesh, base.add(up.scale(1.125 * scale)), right.scale(0.12 * scale), up.scale(0.3 * scale), forward.scale(0.06 * scale), core);
        limb(mesh, base.add(up.scale(1.375 * scale)).add(right.scale(0.375 * scale)), up, forward, right, -swing * 0.8, 0.75 * scale, 0.125 * scale, fill);
        limb(mesh, base.add(up.scale(1.375 * scale)).add(right.scale(-0.375 * scale)), up, forward, right, swing * 0.8, 0.75 * scale, 0.125 * scale, fill);
        double turn = Math.toRadians(pose.headYaw - pose.bodyYaw);
        double tilt = pose.flying ? 0 : Math.toRadians(pose.pitch);
        Vec3 headForward = rotate(forward, up, -turn);
        Vec3 headRight = headForward.cross(up).normalize();
        Vec3 headUp = rotate(up, headRight, tilt);
        headForward = rotate(headForward, headRight, tilt);
        Vec3 neck = base.add(up.scale(1.5 * scale));
        JapanFx.box(mesh, neck.add(headUp.scale(0.25 * scale)), headRight.scale(0.25 * scale), headUp.scale(0.25 * scale), headForward.scale(0.25 * scale), fill);
    }

    private static void limb(World3D.Mesh mesh, Vec3 pivot, Vec3 up, Vec3 forward, Vec3 right, double angle, double length, double half, int color) {
        Vec3 down = up.scale(-Math.cos(angle)).add(forward.scale(Math.sin(angle)));
        Vec3 front = forward.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
        Vec3 center = pivot.add(down.scale(length / 2));
        JapanFx.box(mesh, center, right.scale(half), down.scale(length / 2), front.scale(half), color);
    }

    private static Vec3 rotate(Vec3 v, Vec3 axis, double angle) {
        double c = Math.cos(angle);
        double s = Math.sin(angle);
        return v.scale(c).add(axis.cross(v).scale(s)).add(axis.scale(axis.dot(v) * (1 - c)));
    }
}
