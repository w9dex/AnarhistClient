package dev.features.combat.explosive;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.combat.CombatMemory;
import dev.game.entity.TargetFilter;
import dev.game.inventory.PlayerInv;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

public class TargetPearl extends Module {
    private static final int ROTATION_PRIORITY = 90;
    private static final double GRAVITY = 0.03;
    private static final double AIR_DRAG = 0.99;
    private static final double WATER_DRAG = 0.8;
    private static final double THROW_SPEED = 1.5;
    private static final int SIM_TICKS = 300;
    private static final double ACCEPT_ERROR = 2.5;
    private static final int PENDING_TICKS = 12;

    private final BooleanSetting onlyTarget = add(new BooleanSetting("Only Target", "Follow only pearls thrown by your current target", true));
    private final NumberSetting targetMemory = add(new NumberSetting("Target Memory", "Seconds a target is remembered after you stop fighting it", 12, 1, 30, 1))
        .visibleWhen(onlyTarget::isEnabled);
    private final NumberSetting minDistance = add(new NumberSetting("Min Distance", "Ignore pearls landing closer than this", 10, 8, 20, 1));
    private final BooleanSetting jumpCompensate = add(new BooleanSetting("Jump Compensate", "Jump first when the landing is out of reach from the ground", true));
    private final BooleanSetting avoidEntities = add(new BooleanSetting("Avoid Entities", "Skip throws that would hit someone on the way", true));
    private final BooleanSetting accountWater = add(new BooleanSetting("Account Water", "Simulate the extra drag pearls get in water", true));

    private record Shot(Rotation rotation, double error) {
    }

    private final Set<Integer> seen = new HashSet<>();
    private @Nullable LivingEntity remembered;
    private long rememberedAt;
    private @Nullable Vec3 goal;
    private int pendingTicks;
    private boolean jumped;

    public TargetPearl() {
        super("TargetPearl", "Throws your pearl after an enemy's pearl so you land next to them", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        seen.clear();
        remembered = null;
        goal = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        long now = System.currentTimeMillis();
        LivingEntity current = CombatMemory.get().target();
        if (current != null) {
            remembered = current;
            rememberedAt = now;
        } else if (remembered != null && (now - rememberedAt > targetMemory.get() * 1000 || remembered.isRemoved())) {
            remembered = null;
        }

        if (goal != null) {
            if (--pendingTicks <= 0) goal = null;
            else attemptThrow(player, mc.level);
            return;
        }

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl pearl) || pearl.tickCount > 4 || seen.contains(pearl.getId())) continue;
            if (pearl.getDeltaMovement().lengthSqr() < 0.01) continue;
            seen.add(pearl.getId());
            if (!follows(player, pearl)) continue;
            Vec3 landing = simulate(mc.level, pearl.position(), pearl.getDeltaMovement(), pearl.getOwner(), false);
            if (landing == null || landing.distanceTo(player.position()) < minDistance.get()) continue;
            goal = landing;
            pendingTicks = PENDING_TICKS;
            jumped = false;
            attemptThrow(player, mc.level);
            break;
        }
        if (seen.size() > 256) seen.clear();
    }

    private boolean follows(LocalPlayer player, ThrownEnderpearl pearl) {
        Entity owner = pearl.getOwner();
        if (!(owner instanceof Player thrower) || thrower == player || !TargetFilter.allowed(thrower)) return false;
        return !onlyTarget.isEnabled() || thrower == remembered;
    }

    private void attemptThrow(LocalPlayer player, Level level) {
        Vec3 aimAt = goal;
        if (aimAt == null) return;
        int slot = PlayerInv.findHotbar(s -> s.is(Items.ENDER_PEARL));
        if (slot < 0 || player.getCooldowns().isOnCooldown(PlayerInv.get(slot))) {
            goal = null;
            return;
        }
        Shot shot = solve(player, level, aimAt);
        if (shot == null || shot.error() > ACCEPT_ERROR) {
            if (jumpCompensate.isEnabled() && !jumped && player.onGround()) {
                player.jumpFromGround();
                jumped = true;
            } else if (!jumped || player.onGround()) {
                goal = null;
            }
            return;
        }
        new RotationRequest(shot.rotation())
            .priority(ROTATION_PRIORITY)
            .silent(true)
            .speed(180)
            .driver(RotationDriver.INSTANT)
            .timeout(3)
            .submit();
        Rotation server = RotationProcess.get().getServerRotation();
        if (Math.abs(Mth.wrapDegrees(server.yaw() - shot.rotation().yaw())) > 1 || Math.abs(server.pitch() - shot.rotation().pitch()) > 1) return;
        int previous = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(slot);
        Minecraft.getInstance().gameMode.useItem(player, InteractionHand.MAIN_HAND);
        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), false);
        PlayerInv.select(previous);
        goal = null;
    }

    private @Nullable Shot solve(LocalPlayer player, Level level, Vec3 aimAt) {
        Vec3 origin = player.getEyePosition().subtract(0, 0.1, 0);
        Vec3 inherited = player.getDeltaMovement();
        inherited = new Vec3(inherited.x, player.onGround() ? 0 : inherited.y, inherited.z);
        float yaw = (float) (Mth.atan2(aimAt.z - origin.z, aimAt.x - origin.x) * Mth.RAD_TO_DEG) - 90;

        Shot best = null;
        for (float pitch = -89; pitch <= 89; pitch += 1.5f) {
            best = better(best, tryPitch(level, player, origin, inherited, yaw, pitch, aimAt));
        }
        if (best == null) return null;
        float center = best.rotation().pitch();
        for (float pitch = center - 1.5f; pitch <= center + 1.5f; pitch += 0.15f) {
            best = better(best, tryPitch(level, player, origin, inherited, yaw, Mth.clamp(pitch, -90, 90), aimAt));
        }
        return best;
    }

    private static @Nullable Shot better(@Nullable Shot a, @Nullable Shot b) {
        if (a == null) return b;
        if (b == null) return a;
        return b.error() < a.error() ? b : a;
    }

    private @Nullable Shot tryPitch(Level level, LocalPlayer player, Vec3 origin, Vec3 inherited, float yaw, float pitch, Vec3 aimAt) {
        Vec3 velocity = new Rotation(yaw, pitch).direction().scale(THROW_SPEED).add(inherited);
        Vec3 landing = simulate(level, origin, velocity, player, avoidEntities.isEnabled());
        if (landing == null) return null;
        return new Shot(new Rotation(yaw, pitch), landing.distanceTo(aimAt));
    }

    private @Nullable Vec3 simulate(Level level, Vec3 start, Vec3 velocity, @Nullable Entity owner, boolean entitiesBlock) {
        Vec3 pos = start;
        Vec3 vel = velocity;
        LocalPlayer self = Minecraft.getInstance().player;
        for (int i = 0; i < SIM_TICKS; i++) {
            boolean wet = accountWater.isEnabled() && level.getFluidState(BlockPos.containing(pos)).is(FluidTags.WATER);
            vel = vel.subtract(0, GRAVITY, 0).scale(wet ? WATER_DRAG : AIR_DRAG);
            Vec3 next = pos.add(vel);
            BlockHitResult block = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, self));
            Vec3 end = block.getType() == HitResult.Type.MISS ? next : block.getLocation();
            if (entitiesBlock && hitsEntity(level, pos, end, owner, i)) return null;
            if (block.getType() != HitResult.Type.MISS) return end;
            if (next.y < level.getMinY() - 16) return null;
            pos = next;
        }
        return null;
    }

    private static boolean hitsEntity(Level level, Vec3 from, Vec3 to, @Nullable Entity owner, int tick) {
        AABB sweep = new AABB(from, to).inflate(1);
        for (Entity e : level.getEntities((Entity) null, sweep, e -> e.isPickable() && !e.isSpectator() && !(e instanceof Projectile))) {
            if (e == owner && tick < 2) continue;
            if (e.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) return true;
        }
        return false;
    }
}
