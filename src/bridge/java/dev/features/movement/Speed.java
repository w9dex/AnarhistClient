package dev.features.movement;

import dev.core.event.entity.player.PlayerMoveEvent;
import dev.core.event.entity.player.PlayerTickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.RotationProcess;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class Speed extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "BHop: jumps by itself and runs at a multiple of the sprint speed. Vanilla: a flat speed. Grim: faster only while touching others, inside the room Grim leaves for pushing",
        "BHop", List.of("BHop", "Vanilla", "Grim")));
    private final NumberSetting boost = add(new NumberSetting("Boost", "Jump speed as a multiple of the sprint speed", 1.7, 1, 3, 0.05).visibleWhen(() -> mode.is("BHop")));
    private final NumberSetting airDrag = add(new NumberSetting("Air Drag", "How much of the speed is lost each tick in the air", 0.015, 0, 0.1, 0.005).visibleWhen(() -> mode.is("BHop")));
    private final NumberSetting flat = add(new NumberSetting("Speed", "Blocks per tick", 0.5, 0.2, 2, 0.05).visibleWhen(() -> mode.is("Vanilla")));
    private final NumberSetting strength = add(new NumberSetting("Strength", "Share of the 0.08 Grim allows per entity; vanilla pushing takes some of it", 0.6, 0.1, 1, 0.05).visibleWhen(() -> mode.is("Grim")));
    private final NumberSetting maxEntities = add(new NumberSetting("Max Entities", "How many touching entities count at most", 2, 1, 4, 1).visibleWhen(() -> mode.is("Grim")));

    private double hopSpeed;

    public Speed() {
        super("Speed", "Faster movement: bunny hop or flat speed for HvH, or the push room of Grim", Category.MOVEMENT);
    }

    @Override
    protected void onEnable() {
        hopSpeed = 0;
    }

    private static boolean usable(LocalPlayer player) {
        return !player.isPassenger() && !player.isSpectator() && !player.getAbilities().flying && !player.isInWater()
            && !player.isInLava() && !player.onClimbable() && !player.isFallFlying();
    }

    private static double baseSpeed(LocalPlayer player) {
        double base = 0.2873;
        MobEffectInstance fast = player.getEffect(MobEffects.SPEED);
        if (fast != null) base *= 1 + 0.2 * (fast.getAmplifier() + 1);
        MobEffectInstance slow = player.getEffect(MobEffects.SLOWNESS);
        if (slow != null) base /= 1 + 0.2 * (slow.getAmplifier() + 1);
        return base;
    }

    private static Vec3 direction(LocalPlayer player, float yawDegrees) {
        Vec2 keys = player.input.getMoveVector();
        if (keys.lengthSquared() < 1.0e-4f) return null;
        double length = Math.sqrt(keys.x * keys.x + keys.y * keys.y);
        double strafe = keys.x / length, forward = keys.y / length;
        double yaw = Math.toRadians(yawDegrees);
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        return new Vec3(strafe * cos - forward * sin, 0, forward * cos + strafe * sin);
    }

    @EventHandler
    private void onPlayerTick(PlayerTickEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !usable(player)) return;
        if (mode.is("BHop")) {
            if (player.onGround() && player.input.getMoveVector().lengthSquared() > 1.0e-4f) MoveInput.holdJump();
            return;
        }
        if (!mode.is("Grim")) return;

        Vec3 dir = direction(player, RotationProcess.get().getMovementYaw(player.getYRot()));
        if (dir == null) return;
        AABB reach = player.getBoundingBox().inflate(0.18);
        int touching = player.level().getEntities(player, reach, entity -> entity instanceof LivingEntity living
            && !(entity instanceof ArmorStand) && living.isAlive() && living.isPushable() && !entity.isSpectator()).size();
        touching = Math.min(touching, maxEntities.getInt());
        if (touching == 0) return;
        double add = 0.08 * touching * strength.get();
        player.setDeltaMovement(player.getDeltaMovement().add(dir.x * add, 0, dir.z * add));
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (event.type != MoverType.SELF || mode.is("Grim")) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !usable(player)) return;
        Vec3 dir = direction(player, player.getYRot());
        Vec3 motion = player.getDeltaMovement();
        if (dir == null) {
            hopSpeed = 0;
            return;
        }

        double speed;
        if (mode.is("Vanilla")) {
            speed = flat.get();
        } else {
            double base = baseSpeed(player);
            if (motion.y > 0.4) {
                hopSpeed = base * boost.get();
            } else if (player.onGround()) {
                hopSpeed = base;
            } else {
                hopSpeed = Math.max(base, hopSpeed * (1 - airDrag.get()));
            }
            speed = hopSpeed;
        }
        double x = dir.x * speed, z = dir.z * speed;
        event.movement = new Vec3(x, event.movement.y, z);
        player.setDeltaMovement(x, motion.y, z);
    }
}
