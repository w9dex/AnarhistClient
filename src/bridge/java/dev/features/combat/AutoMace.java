package dev.features.combat;

import dev.features.combat.aura.AttackAura;
import dev.boot.Ruhtles;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.PlayerInv;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class AutoMace extends Module {
    private static final int BOOST_TICKS = 60;

    private final NumberSetting minFall = add(new NumberSetting("Min Fall", "Blocks fallen before the mace comes out", 1.5, 1, 10, 0.5));
    private final NumberSetting groundDistance = add(new NumberSetting("Hit Height", "Hit when this close above the ground or the target", 1, 0.3, 3, 0.1));
    private final NumberSetting range = add(new NumberSetting("Range", "Attack distance", 3.5, 2, 6, 0.1));
    private final BooleanSetting windSwap = add(new BooleanSetting("Wind Swap", "Take the mace after a wind charge or wind burst launch", true));
    private final BooleanSetting predict = add(new BooleanSetting("Predict", "Take the mace early when the fall to the target will be high enough", true));
    private final BooleanSetting onlyLooking = add(new BooleanSetting("Only Looking", "Only hit the target under the crosshair", true));
    private final BooleanSetting autoAttack = add(new BooleanSetting("Auto Attack", "Hit by itself, otherwise only the swap", true));
    private final BooleanSetting swapBack = add(new BooleanSetting("Swap Back", "Bring back the slot you had", true));
    private final NumberSetting swapDelay = add(new NumberSetting("Swap Delay", "Ticks after the hit before the slot comes back", 2, 0, 5, 1));

    private int savedSlot = -1;
    private boolean swapped;
    private int swapBackIn = -1;
    private volatile int boostTicks;
    private boolean lastWindCooldown;
    private int hitTicks;

    public AutoMace() {
        super("AutoMace", "Swaps to the mace and smashes when falling onto a target", Category.COMBAT);
    }

    @Override
    protected void onDisable() {
        swapBackNow();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        if (player.getMainHandItem().is(Items.WIND_CHARGE)) return;

        boolean windCooldown = player.getCooldowns().isOnCooldown(Items.WIND_CHARGE.getDefaultInstance());
        if (windCooldown && !lastWindCooldown) boostTicks = BOOST_TICKS;
        lastWindCooldown = windCooldown;
        if (boostTicks > 0) boostTicks--;

        if (player.onGround()) {
            hitTicks = 0;
            boostTicks = 0;
            swapBackNow();
            return;
        }
        if (hitTicks > 0) {
            hitTicks--;
            if (player.getDeltaMovement().y > 0.2) {
                boostTicks = BOOST_TICKS;
                swapBackIn = -1;
                hitTicks = 0;
            }
        }

        if (swapBackIn >= 0) {
            if (swapBackIn-- == 0) swapBackNow();
            return;
        }
        int mace = PlayerInv.findHotbar(stack -> stack.is(Items.MACE));
        if (mace < 0) {
            swapBackNow();
            return;
        }
        LivingEntity target = target(player);
        if (shouldTakeMace(player, target)) {
            select(mace);
        } else if (swapped && boostTicks == 0) {
            swapBackNow();
            return;
        }

        if (!autoAttack.isEnabled() || target == null || player.distanceTo(target) > range.get() || player.fallDistance < minFall.get()) return;
        if (distanceToGround(player, target) > groundDistance.get()) return;
        if (onlyLooking.isEnabled() && mc.crosshairPickEntity != target) return;
        if (player.getAttackStrengthScale(0.5f) < 0.9f) return;
        select(mace);
        mc.gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation(), false);
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (!swapped) return;
        hitTicks = 5;
        if (swapBack.isEnabled()) swapBackIn = Math.max(swapDelay.getInt(), 1);
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (event.packet instanceof ClientboundExplodePacket explode && explode.playerKnockback().map(v -> v.y > 0.2).orElse(false)) {
            boostTicks = BOOST_TICKS;
        } else if (event.packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == player.getId() && motion.movement().y > 0.4) {
            boostTicks = BOOST_TICKS;
        }
    }

    private boolean shouldTakeMace(LocalPlayer player, @Nullable LivingEntity target) {
        if (boostTicks > 0 && windSwap.isEnabled()) return true;
        if (player.getDeltaMovement().y >= -0.05) return false;
        if (player.fallDistance >= minFall.get()) return true;
        if (!predict.isEnabled() || target == null) return false;
        double below = distanceToGround(player, target);
        return below != Double.MAX_VALUE && player.fallDistance + below >= minFall.get()
            && Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ()) <= range.get() + 3;
    }

    private void select(int mace) {
        int current = PlayerInv.inventory().getSelectedSlot();
        if (current == mace) return;
        if (!swapped) savedSlot = current;
        PlayerInv.select(mace);
        swapped = true;
    }

    private void swapBackNow() {
        if (swapped && swapBack.isEnabled() && savedSlot >= 0) PlayerInv.select(savedSlot);
        savedSlot = -1;
        swapped = false;
        swapBackIn = -1;
    }

    private @Nullable LivingEntity target(LocalPlayer player) {
        if (Ruhtles.MODULES.get(AttackAura.class).getTarget() instanceof LivingEntity living && living.isAlive()) return living;
        LivingEntity best = null;
        double bestDist = range.get() + 3;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity == player || !living.isAlive() || entity instanceof ArmorStand) continue;
            if (entity instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (!TargetFilter.allowed(entity)) continue;
            double dist = player.distanceTo(entity);
            if (dist < bestDist) {
                bestDist = dist;
                best = living;
            }
        }
        return best;
    }

    private static double distanceToGround(LocalPlayer player, @Nullable LivingEntity target) {
        AABB box = player.getBoundingBox();
        double halfX = box.getXsize() / 2;
        double halfZ = box.getZsize() / 2;
        double closest = Double.MAX_VALUE;
        for (double ox : new double[]{0, -halfX, halfX}) {
            for (double oz : new double[]{0, -halfZ, halfZ}) {
                Vec3 start = new Vec3(player.getX() + ox, box.minY, player.getZ() + oz);
                BlockHitResult hit = player.level().clip(new ClipContext(start, start.subtract(0, 30, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() == HitResult.Type.BLOCK) closest = Math.min(closest, box.minY - hit.getLocation().y);
            }
        }
        if (target != null && player.getY() > target.getY()) {
            double aboveHead = box.minY - target.getBoundingBox().maxY;
            if (aboveHead >= 0) closest = Math.min(closest, aboveHead);
        }
        return closest;
    }
}
