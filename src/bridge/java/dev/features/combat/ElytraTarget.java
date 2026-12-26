package dev.features.combat;

import dev.features.combat.aura.AttackAura;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import dev.game.entity.EntityUtil;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import dev.game.world.RayTraceUtil;
import dev.game.entity.TargetFilter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ElytraTarget extends Module {
    private static final int PRIORITY = 80;
    private static final double GRAVITY = 0.08;

    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "What it hunts", List.of("Players", "Mobs", "Animals"), "Players"));
    private final BooleanSetting silent = add(new BooleanSetting("Silent", "Steers only for the server, your camera stays free to look around, like the AttackAura", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away a target may be", 48, 16, 128, 4));
    private final NumberSetting turnSpeed = add(new NumberSetting("Turn Speed", "Degrees the view may turn per tick", 20, 3, 45, 0.5));
    private final NumberSetting clearance = add(new NumberSetting("Clearance", "Blocks kept from the ground and walls", 3, 1.5, 8, 0.5));
    private final NumberSetting lookAhead = add(new NumberSetting("Look Ahead", "Ticks of flight checked before turning", 30, 10, 60, 1));
    private final NumberSetting height = add(new NumberSetting("Height", "How high above the target the passes start", 4, 1, 12, 0.5));
    private final BooleanSetting rockets = add(new BooleanSetting("Rockets", "Fire a rocket when too slow, only into open air", true));
    private final NumberSetting minSpeed = add(new NumberSetting("Min Speed", "Blocks per second that count as too slow", 22, 6, 40, 1).visibleWhen(rockets::isEnabled));
    private final NumberSetting leaveHealth = add(new NumberSetting("Leave Health", "Break off below this many hearts", 4, 0, 10, 0.5));
    private final NumberSetting minDurability = add(new NumberSetting("Min Durability", "Break off when the elytra have less left", 20, 1, 100, 1));

    private enum Phase { APPROACH, STRIKE, EXTEND, TURN, ESCAPE }

    private record Flight(boolean safe, int safeTicks, double minClear, String reason) {
    }

    private static volatile ElytraTarget instance;
    private @Nullable LivingEntity target;
    private Phase phase = Phase.APPROACH;
    private int phaseTicks;
    private int passTicks;
    private double lastDistance;
    private int lastHurt;
    private long lastRocket;
    private int restoreSlot = -1;
    private boolean warned;

    public ElytraTarget() {
        super("ElytraTarget", "Flies attack passes at a target on elytra and never into blocks; the hits are made by TriggerBot, turn it on", Category.COMBAT);
        instance = this;
    }

    public static @Nullable LivingEntity current() {
        ElytraTarget module = instance;
        return module != null && module.isEnabled() ? module.target : null;
    }

    @Override
    protected void onEnable() {
        target = null;
        phase = Phase.APPROACH;
        warned = false;
    }

    @Override
    protected void onDisable() {
        target = null;
        RotationProcess.get().stopRotation(PRIORITY);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (restoreSlot >= 0 && player != null) {
            PlayerInv.select(restoreSlot);
            restoreSlot = -1;
        }
        if (player == null || mc.level == null || !player.isFallFlying() || mc.gui.screen() != null) {
            target = null;
            return;
        }
        if (!dev.boot.Ruhtles.MODULES.get(TriggerBot.class).isEnabled() && !warned) {
            warned = true;
            dev.game.ChatUtil.warn("ElytraTarget only flies, turn on TriggerBot for the hits");
        }

        String leave = leaveReason(player);
        if (leave != null) {
            target = null;
            phase = Phase.ESCAPE;
        } else {
            if (!valid(player, target)) {
                target = pickTarget(player);
                phase = Phase.APPROACH;
                phaseTicks = 0;
            }
            if (target == null) phase = Phase.ESCAPE;
        }

        Vec3 wanted = phase == Phase.ESCAPE ? escapeDirection(player) : steer(player, target);
        Rotation rotation = safeRotation(player, wanted);
        float turn = turnSpeed.getFloat() * (phase == Phase.STRIKE ? 2.5f : 1);
        new RotationRequest(rotation)
            .priority(PRIORITY)
            .silent(silent.isEnabled())
            .moveFix(silent.isEnabled() ? dev.game.rotation.MoveFix.FREE : dev.game.rotation.MoveFix.OFF)
            .speed(turn)
            .driver(RotationDriver.smooth(turn, turn, Math.max(2.5f, turn * 0.5f), 0.6f))
            .timeout(3)
            .submit();
        maybeRocket(player, rotation);
        phaseTicks++;
    }

    private @Nullable String leaveReason(LocalPlayer player) {
        ItemStack elytra = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!elytra.is(Items.ELYTRA) || elytra.getMaxDamage() - elytra.getDamageValue() < minDurability.get()) return "elytra";
        if (player.getHealth() + player.getAbsorptionAmount() <= leaveHealth.get() * 2) return "health";
        if (player.isInWater() || player.isInLava()) return "fluid";
        return null;
    }

    private boolean valid(LocalPlayer player, @Nullable LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved()) return false;
        if (entity.distanceTo(player) > range.get() * 1.25) return false;
        if (!EntityUtil.isTargetable(entity, targets.isEnabled("Players"), targets.isEnabled("Mobs"), targets.isEnabled("Animals")) || !TargetFilter.allowed(entity)) return false;
        return Minecraft.getInstance().level.noCollision(entity, entity.getBoundingBox().deflate(0.05));
    }

    private @Nullable LivingEntity pickTarget(LocalPlayer player) {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity == player || entity.distanceTo(player) > range.get()) continue;
            if (!valid(player, living)) continue;
            if (!RayTraceUtil.canSee(player, entity.getBoundingBox().getCenter())) continue;
            Vec3 to = entity.position().subtract(player.position());
            double angle = Math.acos(Mth.clamp(to.normalize().dot(player.getLookAngle()), -1, 1));
            double score = to.length() * (1 + angle);
            if (score < bestScore) {
                bestScore = score;
                best = living;
            }
        }
        return best;
    }

    private double extendDistance(LocalPlayer player) {
        double speed = Math.max(0.3, player.getDeltaMovement().length());
        double turnRad = Math.toRadians(turnSpeed.get());
        double radius = speed / turnRad;
        return Mth.clamp(radius * 2 + 4, 8, 40);
    }

    private double strikeDistance(LocalPlayer player) {
        return player.entityInteractionRange() + 3 + player.getDeltaMovement().length() * 7;
    }

    private static Vec3 intercept(LocalPlayer player, Vec3 point) {
        Vec3 to = point.subtract(player.getEyePosition());
        Vec3 motion = player.getDeltaMovement();
        if (motion.lengthSqr() < 1.0e-4) return to;
        Vec3 want = to.normalize();
        Vec3 going = motion.normalize();
        Vec3 correction = want.subtract(going);
        return want.add(correction.scale(1.4)).normalize().scale(to.length());
    }

    private static Vec3 meetPoint(LocalPlayer player, LivingEntity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        Vec3 targetMotion = target.position().subtract(target.xo, target.yo, target.zo);
        Vec3 relative = player.getDeltaMovement().subtract(targetMotion);
        Vec3 to = center.subtract(player.getEyePosition());
        double closing = Math.max(0.3, relative.dot(to.normalize()));
        double ticks = Math.min(30, to.length() / closing);
        return center.add(targetMotion.scale(ticks));
    }

    private Vec3 steer(LocalPlayer player, LivingEntity target) {
        Vec3 eyes = player.getEyePosition();
        Vec3 center = target.getBoundingBox().getCenter();
        double distance = center.distanceTo(eyes);
        double speed = Math.max(0.5, player.getDeltaMovement().length());
        Vec3 targetMotion = target.position().subtract(target.xo, target.yo, target.zo);
        Vec3 lead = center.add(targetMotion.scale(Math.min(40, distance / speed)));

        switch (phase) {
            case APPROACH -> {
                if (distance < strikeDistance(player)) setPhase(Phase.STRIKE);
                double above = Math.min(height.get(), Math.max(0, distance - strikeDistance(player)) * 0.25);
                Vec3 aim = intercept(player, lead.add(0, above, 0));
                double horizontal = aim.horizontalDistance();
                if (aim.y < -horizontal * 1.2) aim = new Vec3(aim.x, -horizontal * 1.2, aim.z);
                return aim;
            }
            case STRIKE -> {
                boolean hit = target.hurtTime > lastHurt;
                lastHurt = target.hurtTime;
                boolean receding = distance > lastDistance;
                passTicks = receding ? passTicks + 1 : 0;
                boolean passed = passTicks >= 3 && distance > player.entityInteractionRange() + 4;
                lastDistance = distance;
                if (hit || passed || phaseTicks > 50) setPhase(Phase.EXTEND);
                Vec3 meet = meetPoint(player, target);
                double reachTicks = (distance - player.entityInteractionRange()) / Math.max(0.3, player.getDeltaMovement().length());
                return reachTicks < 4 ? center.add(targetMotion).subtract(eyes) : intercept(player, meet);
            }
            case EXTEND -> {
                Vec3 away = new Vec3(player.getDeltaMovement().x, 0, player.getDeltaMovement().z);
                if (away.lengthSqr() < 1.0e-4) away = eyes.subtract(center).multiply(1, 0, 1);
                double horizontal = Math.hypot(eyes.x - center.x, eyes.z - center.z);
                if (horizontal > extendDistance(player) || phaseTicks > 80) setPhase(Phase.TURN);
                return away.normalize().add(0, eyes.y < center.y + height.get() ? 0.35 : 0.05, 0);
            }
            case TURN -> {
                Vec3 to = lead.add(0, height.get(), 0).subtract(eyes);
                Vec3 motion = player.getDeltaMovement();
                double angle = Math.toDegrees(Math.acos(Mth.clamp(motion.normalize().dot(to.normalize()), -1, 1)));
                if (angle < 35 || phaseTicks > 60) setPhase(Phase.APPROACH);
                return new Vec3(to.x, Math.max(to.y, -to.horizontalDistance() * 0.15), to.z);
            }
            default -> {
                return escapeDirection(player);
            }
        }
    }

    private void setPhase(Phase next) {
        phase = next;
        phaseTicks = 0;
        lastDistance = Double.MAX_VALUE;
        passTicks = 0;
        lastHurt = target == null ? 0 : target.hurtTime;
    }

    private static Vec3 escapeDirection(LocalPlayer player) {
        Vec3 motion = player.getDeltaMovement();
        Vec3 flat = new Vec3(motion.x, 0, motion.z);
        if (flat.lengthSqr() < 1.0e-4) flat = player.getLookAngle().multiply(1, 0, 1);
        return flat.normalize().add(0, 0.45, 0);
    }

    private static Rotation toRotation(Vec3 direction) {
        double horizontal = Math.hypot(direction.x, direction.z);
        float yaw = (float) Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90;
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, horizontal));
        return new Rotation(Mth.wrapDegrees(yaw), Mth.clamp(pitch, -55, 60));
    }

    private Rotation safeRotation(LocalPlayer player, Vec3 wanted) {
        Rotation want = toRotation(wanted);
        boolean nearTarget = target != null && (phase == Phase.STRIKE || phase == Phase.APPROACH)
            && target.distanceTo(player) < strikeDistance(player) + 12;
        List<Rotation> candidates = new ArrayList<>();
        candidates.add(want);
        for (float step : new float[] { 10, 20, 35, 55, 80 }) {
            candidates.add(new Rotation(want.yaw(), Mth.clamp(want.pitch() - step, -55, 60)));
            candidates.add(new Rotation(Mth.wrapDegrees(want.yaw() + step), want.pitch()));
            candidates.add(new Rotation(Mth.wrapDegrees(want.yaw() - step), want.pitch()));
            candidates.add(new Rotation(Mth.wrapDegrees(want.yaw() + step), Mth.clamp(want.pitch() - step * 0.6f, -55, 60)));
            candidates.add(new Rotation(Mth.wrapDegrees(want.yaw() - step), Mth.clamp(want.pitch() - step * 0.6f, -55, 60)));
            candidates.add(new Rotation(want.yaw(), Mth.clamp(want.pitch() + step, -55, 60)));
        }
        Rotation best = null;
        Flight bestFlight = null;
        for (Rotation candidate : candidates) {
            Flight flight = simulate(player, candidate, lookAhead.getInt(), nearTarget);
            if (flight.safe) return candidate;
            if (bestFlight == null || flight.safeTicks > bestFlight.safeTicks) {
                bestFlight = flight;
                best = candidate;
            }
        }
        Rotation climb = new Rotation(Rotation.fromPlayer(player).yaw(), -40);
        Flight climbFlight = simulate(player, climb, lookAhead.getInt(), false);
        return climbFlight.safeTicks >= (bestFlight == null ? 0 : bestFlight.safeTicks) ? climb : best;
    }

    private Flight simulate(LocalPlayer player, Rotation look, int ticks, boolean lowAllowed) {
        double margin = lowAllowed ? 0.4 : Math.min(1.5, clearance.get() * 0.5);
        int commit = Math.min(8, ticks);
        State state = new State(player.position(), player.getDeltaMovement());
        String reason = fly(player, state, look, commit, margin, lowAllowed);
        if (reason != null) return new Flight(false, state.ticks, 0, reason);
        Rotation pullUp = new Rotation(look.yaw(), -35);
        reason = fly(player, state, pullUp, Math.max(12, ticks - commit), Math.min(margin, 0.4), lowAllowed);
        if (reason != null) return new Flight(false, state.ticks, 0, "no way out: " + reason);
        return new Flight(true, ticks, 0, "");
    }

    private static final class State {
        Vec3 position;
        Vec3 motion;
        int ticks;

        State(Vec3 position, Vec3 motion) {
            this.position = position;
            this.motion = motion;
        }
    }

    private @Nullable String fly(LocalPlayer player, State state, Rotation look, int ticks, double margin, boolean lowAllowed) {
        ClientLevel level = Minecraft.getInstance().level;
        AABB box = player.getBoundingBox();
        double width = box.getXsize();
        double boxHeight = box.getYsize();
        Vec3 lookVec = lookVector(look);
        for (int tick = 0; tick < ticks; tick++, state.ticks++) {
            Vec3 position = state.position;
            Vec3 motion = glide(state.motion, lookVec, look.pitch());
            Vec3 next = position.add(motion);
            int steps = Math.max(1, (int) Math.ceil(motion.length() / 0.33));
            for (int s = 1; s <= steps; s++) {
                Vec3 at = position.lerp(next, (double) s / steps);
                AABB body = AABB.ofSize(at.add(0, boxHeight / 2, 0), width, boxHeight, width);
                if (!level.noCollision(player, body.inflate(margin * 0.5))) return "block";
            }
            state.position = next;
            state.motion = motion;
            AABB body = AABB.ofSize(next.add(0, boxHeight / 2, 0), width, boxHeight, width);
            BlockPos feet = BlockPos.containing(next);
            if (!level.hasChunkAt(feet)) return "unloaded";
            if (!level.getWorldBorder().isWithinBounds(next)) return "border";
            if (next.y < level.getMinY() + 6) return "void";
            if (!level.noCollision(player, body.move(0, -margin, 0))) return "ground";
            if (!level.noCollision(player, body.move(0, 0.8, 0))) return "ceiling";
            FluidState fluid = level.getFluidState(feet);
            if (!fluid.isEmpty()) return "fluid";
            if (!lowAllowed && lavaBelow(level, feet, 3)) return "lava below";
            if (tick % 2 == 0 && dangerousNear(level, body.inflate(0.5))) return "danger";
            if (motion.horizontalDistance() > 1.3 && !level.noCollision(player, body.inflate(lowAllowed ? 0.4 : 1.0, 0, lowAllowed ? 0.4 : 1.0))) return "fast near wall";
        }
        return null;
    }

    private static Vec3 lookVector(Rotation look) {
        float pitch = (float) Math.toRadians(look.pitch());
        float yaw = (float) Math.toRadians(-look.yaw());
        return new Vec3(Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private static Vec3 glide(Vec3 movement, Vec3 look, float pitchDegrees) {
        float lean = (float) Math.toRadians(pitchDegrees);
        double lookHor = Math.sqrt(look.x * look.x + look.z * look.z);
        double moveHor = movement.horizontalDistance();
        double lift = Mth.square(Math.cos(lean));
        movement = movement.add(0, GRAVITY * (-1 + lift * 0.75), 0);
        if (movement.y < 0 && lookHor > 0) {
            double convert = movement.y * -0.1 * lift;
            movement = movement.add(look.x * convert / lookHor, convert, look.z * convert / lookHor);
        }
        if (lean < 0 && lookHor > 0) {
            double convert = moveHor * -Mth.sin(lean) * 0.04;
            movement = movement.add(-look.x * convert / lookHor, convert * 3.2, -look.z * convert / lookHor);
        }
        if (lookHor > 0) {
            movement = movement.add((look.x / lookHor * moveHor - movement.x) * 0.1, 0, (look.z / lookHor * moveHor - movement.z) * 0.1);
        }
        return movement.multiply(0.99, 0.98, 0.99);
    }

    private static boolean lavaBelow(ClientLevel level, BlockPos feet, int depth) {
        for (int d = 1; d <= depth; d++) {
            BlockPos below = feet.below(d);
            FluidState fluid = level.getFluidState(below);
            if (!fluid.isEmpty() && level.getBlockState(below).is(Blocks.LAVA)) return true;
            if (!level.getBlockState(below).isAir()) return false;
        }
        return false;
    }

    private static boolean dangerousNear(ClientLevel level, AABB area) {
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(area.minX, area.minY - 1, area.minZ), BlockPos.containing(area.maxX, area.maxY, area.maxZ))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE) || state.is(Blocks.WITHER_ROSE)) return true;
        }
        return false;
    }

    private void maybeRocket(LocalPlayer player, Rotation look) {
        if (!rockets.isEnabled() || phase == Phase.STRIKE) return;
        double speed = player.getDeltaMovement().length() * 20;
        long now = System.currentTimeMillis();
        boolean far = target != null && (phase == Phase.APPROACH || phase == Phase.TURN) && target.distanceTo(player) > 28;
        boolean slow = speed < minSpeed.get() || far && speed < minSpeed.get() * 1.6;
        if (!slow || now - lastRocket < 1000) return;
        float flying = RotationProcess.get().isSilent() ? RotationProcess.get().getServerRotation().yaw() : player.getYRot();
        if (Math.abs(Mth.wrapDegrees(flying - look.yaw())) > 15 || !simulate(player, look, lookAhead.getInt() + 20, false).safe) return;
        int rocket = PlayerInv.findHotbar(stack -> stack.is(Items.FIREWORK_ROCKET));
        if (rocket < 0) return;
        int selected = PlayerInv.inventory().getSelectedSlot();
        if (rocket != selected) {
            restoreSlot = selected;
            PlayerInv.select(rocket);
        }
        ItemUse.use();
        lastRocket = now;
    }
}
