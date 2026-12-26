package dev.features.combat.aura;

import dev.game.rotation.Rotation;
import dev.game.rotation.modes.AimTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;

public final class AttackLogic {

    private enum ShieldState {
        IDLE,
        UNPRESSING,
        WAITING_REBLOCK
    }

    private long cooldownStart = System.currentTimeMillis();
    private ShieldState shieldState = ShieldState.IDLE;
    private long shieldTimerStart = System.currentTimeMillis();
    private int axeSavedSlot = -1;

    private boolean cooldownFinished(double delay) {
        return System.currentTimeMillis() - delay >= cooldownStart;
    }

    public static long getMsCooldown() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 500L;

        double attackSpeed = Math.max(0.1, player.getAttributeValue(Attributes.ATTACK_SPEED));
        double delayTicks = 20.0 / attackSpeed;
        long ticks = (long) Math.floor(0.9 * delayTicks - 0.5) + 1;
        long msCooldown = Math.max(450L, (ticks + 1) * 50L - 30L);
        return (long) (msCooldown + random(5, 25) + (isServer("copytime") ? random(0, 30) : 0));
    }

    private static float random(double min, double max) {
        return (float) (min + (max - min) * Math.random());
    }

    private static boolean isServer(String name) {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getCurrentServer();
        return server != null && server.ip != null && server.ip.toLowerCase().contains(name);
    }

    public void restartCooldown() {
        cooldownStart = System.currentTimeMillis();
    }

    public boolean msCooldownReached(long msOffset) {
        return cooldownFinished(getMsCooldown() + msOffset);
    }

    public static boolean isPlayerInCriticalState() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        boolean sentOnGround = ((dev.mixin.entity.LocalPlayerAccessor) player).getLastOnGround();
        if (player.onGround() || sentOnGround || player.fallDistance <= 0) return false;
        if (dev.features.combat.aura.CritHelper.get().getServerFallDistance() <= 0) return false;
        float minFall = (isServer("copytime") || isServer("funtime")) && !lowCeiling(player) ? random(0.01F, 0.05F) : 0;
        return player.fallDistance > minFall;
    }

    public static boolean lowCeiling(LocalPlayer player) {
        return !player.level().noCollision(player, player.getBoundingBox().expandTowards(0, 1.0, 0));
    }

    public static boolean isBestMomentToHit(boolean fallCheck, boolean smartCrits) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return true;

        if (player.getMainHandItem().getItem() == Items.MACE) {
            if (player.onGround()) return false;
            return !fallCheck || player.fallDistance > 0.0;
        }

        if (!fallCheck) return true;
        if (isPlayerInCriticalState()) return true;

        boolean smart = smartCrits && !mc.options.keyJump.isDown();
        return smart || hasMovementRestrictions();
    }

    public static boolean anyEntityOnRay(LivingEntity livingIn, double range, Rotation rotation, boolean ignoreBlocks) {
        if (livingIn == null || Minecraft.getInstance().player == null) return false;
        return AimTrace.rayTraceEntity(rotation.yaw(), rotation.pitch(), (float) range, livingIn, ignoreBlocks);
    }

    public boolean shouldAttack(LivingEntity livingTarget, boolean rayCast, boolean distanceCheck, boolean fallCheck,
                                long cooldownMSOffset, float attackRange, Rotation rotation, boolean ignoreBlocks,
                                boolean smartCrits) {
        if (distanceCheck && livingTarget != null && !AimTrace.validDistance(livingTarget, attackRange))
            return false;

        if (!msCooldownReached(cooldownMSOffset))
            return false;

        boolean validNext = isBestMomentToHit(fallCheck, smartCrits);

        if (validNext && rayCast && !anyEntityOnRay(livingTarget, attackRange, rotation, ignoreBlocks))
            validNext = false;

        return validNext;
    }

    public boolean resetSprintTick(LivingEntity targetIn, float attackRange, Rotation rotation, boolean smartCrits) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean sprintWanted = player != null && (sprintingForServer() || wantsToSprint(player));
        if (targetIn != null && sprintWanted && shouldAttack(targetIn, false, true, false, -50L, attackRange, rotation, true, smartCrits)) {
            if (!player.onGround() && !player.isInWater()) {
                return player.getDeltaMovement().y <= .0030162615090425808;
            }
        }
        return false;
    }

    public static boolean wantsToSprint(LocalPlayer player) {
        Minecraft mc = Minecraft.getInstance();
        return mc.options.keySprint.isDown() || player.input.keyPresses.sprint();
    }

    public static boolean serverSeesSprint() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && ((dev.mixin.entity.LocalPlayerAccessor) player).getWasSprinting();
    }

    public static boolean sprintingForServer() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        return player.isSprinting() || ((dev.mixin.entity.LocalPlayerAccessor) player).getWasSprinting();
    }

    private boolean useEntity(LocalPlayer player, boolean keepSprint, Runnable hit) {
        if (player.getMainHandItem().getItem() == Items.MACE && player.onGround()) return false;

        boolean sprintsInAir = keepSprint && player.isSprinting() && !player.onGround() && !hasMovementRestrictions();
        Vec3 motion = player.getDeltaMovement();
        hit.run();
        cooldownStart = System.currentTimeMillis();
        if (sprintsInAir) keepRunning(player, motion);
        return true;
    }

    private static void keepRunning(LocalPlayer player, Vec3 motionBeforeHit) {
        player.setSprinting(true);
        Vec3 now = player.getDeltaMovement();
        if (now.y == motionBeforeHit.y) player.setDeltaMovement(motionBeforeHit.x, now.y, motionBeforeHit.z);
    }

    public static int getAxeSlot() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return -1;
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(ItemTags.AXES)) {
                return i;
            }
        }
        return -1;
    }

    public static boolean hasMovementRestrictions() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        return player.hasEffect(MobEffects.BLINDNESS)
                || player.hasEffect(MobEffects.LEVITATION)
                || player.hasEffect(MobEffects.SLOW_FALLING)
                || player.isPassenger()
                || isPlayerInBlock(player)
                || player.isUnderWater()
                || player.isInWater()
                || player.isInLava()
                || player.onClimbable()
                || (!canChangeIntoPose(player, Pose.STANDING) && player.isCrouching())
                || player.getAbilities().flying;
    }

    private static boolean isPlayerInBlock(LocalPlayer player) {
        return BlockPos.betweenClosedStream(player.getBoundingBox().deflate(1.0e-3))
                .anyMatch(pos -> player.level().getBlockState(pos).is(Blocks.COBWEB));
    }

    private static boolean canChangeIntoPose(LocalPlayer player, Pose pose) {
        return player.level().noCollision(player, player.getDimensions(pose).makeBoundingBox(player.position()).deflate(1.0E-7));
    }

    public static boolean isShieldActive() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return false;
        return player.isBlocking()
                || (player.isUsingItem() && player.getUseItem().getItem() instanceof ShieldItem)
                || (mc.options != null && mc.options.keyUse.isDown() && (player.getOffhandItem().getItem() instanceof ShieldItem || player.getMainHandItem().getItem() instanceof ShieldItem));
    }

    private static boolean holdingRmb() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler != null && mc.mouseHandler.isRightPressed();
    }

    private boolean shieldTimerReached(long ms) {
        return System.currentTimeMillis() - shieldTimerStart > ms;
    }

    public void tickShield(boolean targetChanged, boolean targetValid) {
        Minecraft mc = Minecraft.getInstance();
        if (targetChanged) {
            if (shieldState == ShieldState.UNPRESSING || shieldState == ShieldState.WAITING_REBLOCK) {
                if (holdingRmb()) mc.options.keyUse.setDown(true);
            }
            shieldState = ShieldState.IDLE;
        }

        restoreSlotAfterAxe();

        if (shieldState == ShieldState.WAITING_REBLOCK) {
            if (shieldTimerReached(50L)) {
                shieldState = ShieldState.IDLE;
                if (holdingRmb()) mc.options.keyUse.setDown(true);
            }
        }

        if (shieldState == ShieldState.UNPRESSING) {
            if (shieldTimerReached(250L) || !targetValid) {
                shieldState = ShieldState.IDLE;
                if (holdingRmb()) mc.options.keyUse.setDown(true);
            }
        }
    }

    public boolean attackEntity(LivingEntity target, float attackRange, Rotation rotation, boolean ignoreBlocks,
                                boolean smartCrits, BooleanSupplier modeReady, boolean unpressShield, boolean breakShield,
                                boolean packetOrSilentSprint, Runnable hit) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null) return false;
        if (AimTrace.getStrictDistance(target) >= attackRange) return false;

        boolean canAttack = shouldAttack(target, true, true, true, 0L, attackRange, rotation, ignoreBlocks, smartCrits);
        if (!canAttack || !modeReady.getAsBoolean()) return false;

        if (unpressShield && isShieldActive()) {
            if (shieldState == ShieldState.IDLE) {
                mc.options.keyUse.setDown(false);
                if (mc.gameMode != null && mc.player != null) {
                    mc.gameMode.releaseUsingItem(mc.player);
                    mc.player.stopUsingItem();
                }
                shieldState = ShieldState.UNPRESSING;
                shieldTimerStart = System.currentTimeMillis();
                return false;
            } else if (shieldState == ShieldState.UNPRESSING) {
                mc.options.keyUse.setDown(false);
                if (!shieldTimerReached(50L)) {
                    return false;
                }
            }
        }

        if (breakShield && target instanceof Player player && player.isBlocking()) {
            int axeSlot = getAxeSlot();
            int currentSlot = mc.player.getInventory().getSelectedSlot();
            if (axeSlot != -1 && axeSlot != currentSlot) {
                axeSavedSlot = currentSlot;
                mc.player.getInventory().setSelectedSlot(axeSlot);
            }
        }

        boolean hitDone = useEntity(mc.player, packetOrSilentSprint, hit);

        if (shieldState == ShieldState.UNPRESSING) {
            shieldState = ShieldState.WAITING_REBLOCK;
            shieldTimerStart = System.currentTimeMillis();
        }
        return hitDone;
    }

    public void disable() {
        Minecraft mc = Minecraft.getInstance();
        if (shieldState == ShieldState.UNPRESSING || shieldState == ShieldState.WAITING_REBLOCK) {
            if (holdingRmb()) mc.options.keyUse.setDown(true);
        }
        shieldState = ShieldState.IDLE;
        restoreSlotAfterAxe();
    }

    private void restoreSlotAfterAxe() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (axeSavedSlot != -1 && player != null) player.getInventory().setSelectedSlot(axeSavedSlot);
        axeSavedSlot = -1;
    }
}
