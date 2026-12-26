package dev.features.combat.aura;

import dev.game.entity.EntityUtil;
import dev.boot.Ruhtles;
import dev.core.event.entity.player.SendMovementPacketsEvent;
import dev.core.event.game.GameLeftEvent;
import dev.mixin.entity.LocalPlayerAccessor;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class CritHelper {

    private static final double SERVER_ATTACK_BUFFER = 3.0;

    private static final CritHelper INSTANCE = new CritHelper();

    private LocalPlayer tracked;
    private double lastSentY;
    private double serverFallDistance;

    private CritHelper() {}

    public static CritHelper get() {
        return INSTANCE;
    }

    public void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onSendPost(SendMovementPacketsEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        LocalPlayerAccessor sent = (LocalPlayerAccessor) player;
        double y = sent.getYLast();
        if (player != tracked) {
            tracked = player;
            lastSentY = y;
            serverFallDistance = 0;
            return;
        }

        if (sent.getLastOnGround() || player.fallDistance <= 0) {
            serverFallDistance = 0;
        } else if (y < lastSentY) {
            serverFallDistance += lastSentY - y;
        }
        lastSentY = y;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        tracked = null;
        serverFallDistance = 0;
    }

    public double getServerFallDistance() {
        return serverFallDistance;
    }

    public boolean fallCheck(LocalPlayer player, double minFall) {
        return player.fallDistance > minFall && player.getDeltaMovement().y < 0;
    }

    public boolean distanceCheck(LocalPlayer player, Entity target, double range) {
        return EntityUtil.distanceToBox(player.getEyePosition(), target.getBoundingBox()) <= range
                && player.isWithinAttackRange(player.getMainHandItem(), target.getBoundingBox(), SERVER_ATTACK_BUFFER);
    }

    public boolean serverCheck(LocalPlayer player) {
        LocalPlayerAccessor sent = (LocalPlayerAccessor) player;
        return player == tracked && !sent.getLastOnGround() && serverFallDistance > 0 && !sent.getWasSprinting();
    }

    public boolean environmentCheck(LocalPlayer player, Entity target) {
        return !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isMobilityRestricted()
                && !player.isPassenger()
                && target instanceof LivingEntity;
    }

    public boolean strengthCheck(LocalPlayer player) {
        return player.getAttackStrengthScale(0.5f) > 0.9f;
    }

    public boolean restricted(LocalPlayer player) {
        return player.hasEffect(MobEffects.BLINDNESS)
                || player.hasEffect(MobEffects.LEVITATION)
                || player.hasEffect(MobEffects.SLOW_FALLING)
                || inCobweb(player)
                || player.isInWater()
                || player.isUnderWater()
                || player.isInLava()
                || player.onClimbable()
                || player.isCrouching() && !canStandUp(player)
                || player.getAbilities().flying
                || player.isFallFlying()
                || player.isPassenger();
    }

    private static boolean inCobweb(LocalPlayer player) {
        return net.minecraft.core.BlockPos.betweenClosedStream(player.getBoundingBox().deflate(1.0e-3))
                .anyMatch(pos -> player.level().getBlockState(pos).is(net.minecraft.world.level.block.Blocks.COBWEB));
    }

    private static boolean canStandUp(LocalPlayer player) {
        return player.level().noCollision(player, player.getDimensions(net.minecraft.world.entity.Pose.STANDING)
                .makeBoundingBox(player.position()).deflate(1.0e-7));
    }

    public boolean airborneNextTick(LocalPlayer player) {
        double nextY = (player.getDeltaMovement().y - player.getGravity()) * 0.98;
        return player.level().noCollision(player, player.getBoundingBox().move(0, nextY, 0));
    }

    public boolean critState(LocalPlayer player) {
        if (player.onGround() || player.fallDistance <= 0) return false;
        if (!(player.fallDistance < 0.08 || airborneNextTick(player))) return false;
        if (player.isSprinting()) return false;
        LocalPlayerAccessor sent = (LocalPlayerAccessor) player;
        return !sent.getLastOnGround() && !sent.getWasSprinting();
    }

    public boolean canCrit(LocalPlayer player, Entity target, double minFall, double range) {
        return fallCheck(player, minFall)
                && distanceCheck(player, target, range)
                && serverCheck(player)
                && environmentCheck(player, target)
                && !player.isSprinting()
                && strengthCheck(player);
    }

    public boolean isCritReachable(LocalPlayer player, Entity target, boolean sprintReset) {
        if (!(target instanceof LivingEntity)) return false;
        if (player.onClimbable() || player.isInWater() || player.isInLava() || player.isMobilityRestricted() || player.isPassenger()) return false;
        if (player.getAbilities().flying || player.isFallFlying()
                || player.hasEffect(MobEffects.LEVITATION) || player.hasEffect(MobEffects.SLOW_FALLING)) return false;
        if (player.isSprinting() && !sprintReset) return false;
        return !player.onGround() || player.input.keyPresses.jump();
    }
}
