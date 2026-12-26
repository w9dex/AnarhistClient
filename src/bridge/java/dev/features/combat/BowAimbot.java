package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationRequest;
import dev.game.entity.EntityUtil;
import dev.game.world.RayTraceUtil;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class BowAimbot extends Module {
    private static final int PRIORITY = 40;

    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "What it aims at", List.of("Players", "Mobs", "Animals"), "Players"));
    private final NumberSetting fov = add(new NumberSetting("FOV", "Only targets this many degrees around the crosshair", 60, 10, 180, 5));
    private final NumberSetting range = add(new NumberSetting("Range", "", 60, 10, 120, 5));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast the aim moves, degrees per tick", 18, 3, 60, 1));
    private final BooleanSetting predict = add(new BooleanSetting("Predict", "Aim where the target will be", true));
    private final BooleanSetting autoRelease = add(new BooleanSetting("Auto Release", "Let go at full draw when the aim is on", true));

    public BowAimbot() {
        super("BowAimbot", "Aims the bow with lead and drop, lets go at full draw", Category.COMBAT);
    }

    private LivingEntity pickTarget(LocalPlayer player) {
        LivingEntity best = null;
        double bestAngle = fov.get() / 2;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity == player || player.distanceTo(entity) > range.get()) continue;
            if (!EntityUtil.isTargetable(entity, targets.isEnabled("Players"), targets.isEnabled("Mobs"), targets.isEnabled("Animals")) || !TargetFilter.allowed(entity)) continue;
            Vec3 center = entity.getBoundingBox().getCenter();
            if (!RayTraceUtil.canSee(player, center) && !RayTraceUtil.canSee(player, entity.getEyePosition())) continue;
            Vec3 to = center.subtract(player.getEyePosition()).normalize();
            double angle = Math.toDegrees(Math.acos(Mth.clamp(to.dot(player.getLookAngle()), -1, 1)));
            if (angle < bestAngle) {
                bestAngle = angle;
                best = living;
            }
        }
        return best;
    }

    private static float solvePitch(double velocity, double dx, double dy) {
        float best = 0;
        double bestError = Double.MAX_VALUE;
        for (float pitch = -60; pitch <= 30; pitch += 0.25f) {
            double rad = Math.toRadians(-pitch);
            double vx = Math.cos(rad) * velocity;
            double vy = Math.sin(rad) * velocity;
            double x = 0;
            double y = 0;
            for (int tick = 0; tick < 200 && x < dx; tick++) {
                x += vx;
                y += vy;
                vx *= 0.99;
                vy = vy * 0.99 - 0.05;
            }
            double error = Math.abs(y - dy);
            if (x >= dx && error < bestError) {
                bestError = error;
                best = pitch;
            }
        }
        return best;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || !player.isUsingItem() || !(player.getUseItem().getItem() instanceof BowItem)) return;
        LivingEntity target = pickTarget(player);
        if (target == null) return;
        int drawn = player.getTicksUsingItem();
        float power = Math.max(0.1f, BowItem.getPowerForTime(Math.max(drawn, 20)));
        double velocity = power * 3;

        Vec3 eyes = player.getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter();
        if (predict.isEnabled()) {
            Vec3 motion = target.position().subtract(target.xo, target.yo, target.zo);
            for (int i = 0; i < 2; i++) {
                double ticks = aim.distanceTo(eyes) / velocity;
                aim = target.getBoundingBox().getCenter().add(motion.x * ticks, motion.y > 0 ? 0 : motion.y * ticks * 0.5, motion.z * ticks);
            }
        }
        Vec3 delta = aim.subtract(eyes);
        double horizontal = Math.hypot(delta.x, delta.z);
        float yaw = (float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90;
        float pitch = solvePitch(velocity, horizontal, delta.y);
        Rotation wanted = new Rotation(yaw, pitch);
        new RotationRequest(wanted)
            .priority(PRIORITY)
            .silent(false)
            .speed(speed.getFloat())
            .driver(RotationDriver.smooth(speed.getFloat(), speed.getFloat() * 0.8f, Math.max(1.2f, speed.getFloat() * 0.2f), 0.3f))
            .timeout(3)
            .submit();

        if (!autoRelease.isEnabled() || drawn < 20) return;
        Rotation now = Rotation.fromPlayer(player);
        if (Math.abs(Mth.wrapDegrees(now.yaw() - yaw)) < 1.2f && Math.abs(now.pitch() - pitch) < 1.2f) {
            mc.gameMode.releaseUsingItem(player);
            mc.options.keyUse.setDown(false);
        }
    }
}
