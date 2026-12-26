package dev.features.movement;

import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.features.combat.aura.AttackAura;
import dev.game.entity.MoveInput;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Steps out of the way of arrows, tridents and thrown items that are about to hit you. */
public class AutoDodge extends Module {
    private static final double MARGIN = 0.35;
    private static final long ATTACK_GRACE_MS = 600;

    private final MultiModeSetting types = add(new MultiModeSetting("Projectiles", "Which flying things to step away from",
        List.of("Arrows", "Tridents", "Potions", "Snowballs"), "Arrows", "Tridents", "Potions", "Snowballs"));
    private final NumberSetting distance = add(new NumberSetting("Reaction Distance", "Only reacts to projectiles this close, in blocks", 24, 4, 64, 1));
    private final NumberSetting time = add(new NumberSetting("Reaction Time", "Only reacts when the hit is at most this many ticks away", 12, 2, 40, 1));
    private final NumberSetting length = add(new NumberSetting("Dodge Ticks", "How many ticks the side key is held", 4, 1, 12, 1));
    private final BooleanSetting jump = add(new BooleanSetting("Jump", "Also jumps when the dodge starts on the ground", false));
    private final BooleanSetting notAttacking = add(new BooleanSetting("Only Not Attacking", "Skips while you attack or AttackAura has a target", true));

    private int dodgeTicks;
    private double wantX, wantZ;
    private boolean jumpPending;
    private boolean overriding;
    private long lastAttack;

    public AutoDodge() {
        super("AutoDodge", "Steps aside from arrows and thrown items that are about to hit you", Category.MOVEMENT);
    }

    @Override
    protected void onDisable() {
        stop(Minecraft.getInstance());
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        stop(Minecraft.getInstance());
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!event.isCancelled()) lastAttack = System.currentTimeMillis();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null || !usable(player)) {
            stop(mc);
            return;
        }
        if (dodgeTicks <= 0 && !(notAttacking.isEnabled() && attacking(mc))) {
            Entity threat = findThreat(mc, player);
            if (threat != null && chooseSide(mc.level, player, threat)) {
                dodgeTicks = length.getInt();
                jumpPending = jump.isEnabled();
            }
        }
        if (dodgeTicks <= 0) {
            stop(mc);
            return;
        }
        dodgeTicks--;
        press(mc, player);
        if (jumpPending && player.onGround()) {
            MoveInput.holdJump();
            jumpPending = false;
        }
    }

    private static boolean usable(LocalPlayer player) {
        return !player.isPassenger() && !player.getAbilities().flying && !player.isFallFlying() && !player.isSpectator();
    }

    private boolean attacking(Minecraft mc) {
        if (mc.options.keyAttack.isDown() || System.currentTimeMillis() - lastAttack < ATTACK_GRACE_MS) return true;
        AttackAura aura = Ruhtles.MODULES.get(AttackAura.class);
        return aura != null && aura.isEnabled() && aura.getTarget() != null;
    }

    private boolean watched(Entity entity) {
        if (entity instanceof ThrownTrident) return types.isEnabled("Tridents");
        if (entity instanceof AbstractArrow) return types.isEnabled("Arrows");
        if (entity instanceof AbstractThrownPotion) return types.isEnabled("Potions");
        if (entity instanceof Snowball || entity instanceof ThrownEgg) return types.isEnabled("Snowballs");
        return false;
    }

    /** The nearest projectile whose predicted path enters your box soon enough, or null. */
    private @Nullable Entity findThreat(Minecraft mc, LocalPlayer player) {
        double max = distance.get() * distance.get();
        AABB box = player.getBoundingBox().inflate(MARGIN);
        Entity best = null;
        int bestTicks = Integer.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof Projectile projectile) || !watched(entity) || entity.distanceToSqr(player) > max) continue;
            if (projectile.getOwner() == player) continue;
            if (entity.getDeltaMovement().lengthSqr() < 0.01) continue; // stuck in the ground or not moving
            int ticks = ticksToHit(mc.level, entity, box);
            if (ticks >= 0 && ticks < bestTicks) {
                bestTicks = ticks;
                best = entity;
            }
        }
        return best;
    }

    /** Steps the projectile forward with gravity and drag; the tick it enters the box, or -1 when it misses or hits a block first. */
    private int ticksToHit(Level level, Entity projectile, AABB box) {
        Vec3 position = projectile.position();
        Vec3 velocity = projectile.getDeltaMovement();
        double gravity = projectile.getGravity();
        int limit = time.getInt();
        for (int tick = 0; tick <= limit; tick++) {
            Vec3 next = position.add(velocity);
            if (box.contains(position) || box.clip(position, next).isPresent()) return tick;
            BlockHitResult block = level.clip(new ClipContext(position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
            if (block.getType() != HitResult.Type.MISS) return -1;
            position = next;
            velocity = velocity.scale(0.99).add(0, -gravity, 0);
        }
        return -1;
    }

    /** Picks the side away from the flight line, or the other one when that side is a wall or a drop. */
    private boolean chooseSide(Level level, LocalPlayer player, Entity threat) {
        Vec3 velocity = threat.getDeltaMovement();
        double hx = velocity.x, hz = velocity.z;
        double horizontal = Math.hypot(hx, hz);
        double px, pz;
        if (horizontal < 0.05) {
            // falling almost straight down: step sideways to where you look
            double yaw = Math.toRadians(player.getYRot());
            px = Math.cos(yaw);
            pz = Math.sin(yaw);
        } else {
            px = -hz / horizontal;
            pz = hx / horizontal;
        }
        double rx = player.getX() - threat.getX(), rz = player.getZ() - threat.getZ();
        int side = rx * px + rz * pz >= 0 ? 1 : -1;
        if (!free(level, player, px * side, pz * side)) {
            if (!free(level, player, -px * side, -pz * side)) return false;
            side = -side;
        }
        wantX = px * side;
        wantZ = pz * side;
        return true;
    }

    private static boolean free(Level level, LocalPlayer player, double dx, double dz) {
        AABB box = player.getBoundingBox();
        AABB moved = box.move(dx, 0, dz);
        if (!level.noCollision(player, moved) && !level.noCollision(player, moved.move(0, 0.6, 0))) return false;
        if (!player.onGround()) return true;
        AABB below = new AABB(moved.minX, moved.minY - 3, moved.minZ, moved.maxX, moved.minY - 0.001, moved.maxZ);
        return !level.noCollision(player, below);
    }

    /** Holds the movement keys that point closest to the dodge direction for your camera. */
    private void press(Minecraft mc, LocalPlayer player) {
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        int bestForward = 0, bestStrafe = 0;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int f = -1; f <= 1; f++) {
            for (int s = -1; s <= 1; s++) {
                if (f == 0 && s == 0) continue;
                double scale = f != 0 && s != 0 ? Math.sqrt(2) : 1;
                double dot = ((s * cos - f * sin) * wantX + (f * cos + s * sin) * wantZ) / scale;
                if (dot > bestDot) {
                    bestDot = dot;
                    bestForward = f;
                    bestStrafe = s;
                }
            }
        }
        mc.options.keyUp.setDown(bestForward > 0);
        mc.options.keyDown.setDown(bestForward < 0);
        mc.options.keyLeft.setDown(bestStrafe > 0);
        mc.options.keyRight.setDown(bestStrafe < 0);
        overriding = true;
    }

    /** Gives the movement keys back to the keyboard. */
    private void stop(Minecraft mc) {
        dodgeTicks = 0;
        jumpPending = false;
        if (!overriding) return;
        overriding = false;
        boolean typing = mc.gui.screen() != null;
        for (KeyMapping key : new KeyMapping[] { mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight }) {
            InputConstants.Key bound = InputConstants.getKey(key.saveString());
            if (bound.getType() != InputConstants.Type.KEYBOARD) {
                key.setDown(false);
                continue;
            }
            key.setDown(!typing && InputConstants.isKeyDown(bound.getValue()));
        }
    }
}
