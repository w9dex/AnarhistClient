package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.world.BlockPlace;
import dev.game.combat.ExplosionDamage;
import dev.game.inventory.PlayerInv;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;

public class AutoAnchor extends Module {
    private static final int PRIORITY = 60;

    private final NumberSetting targetRange = add(new NumberSetting("Target Range", "Targets this close", 10, 1, 15, 0.5));
    private final NumberSetting placeRange = add(new NumberSetting("Place Range", "Reach for placing anchors", 5, 1, 6, 0.1));
    private final NumberSetting explodeRange = add(new NumberSetting("Explode Range", "Reach for charging and setting off anchors", 5, 1, 6, 0.1));
    private final NumberSetting minDamage = add(new NumberSetting("Min Damage", "Least damage to the target, health points", 6, 1, 20, 0.5));
    private final NumberSetting maxSelfDamage = add(new NumberSetting("Max Self Damage", "Most damage to you, health points", 8, 1, 20, 0.5));
    private final NumberSetting placeDelay = add(new NumberSetting("Place Delay", "Ticks between placements", 0, 0, 20, 1));
    private final NumberSetting breakDelay = add(new NumberSetting("Explode Delay", "Ticks between charges and blasts", 0, 0, 20, 1));
    private final BooleanSetting swapBack = add(new BooleanSetting("Swap Back", "The slot you had comes back after each action", true));
    private final BooleanSetting rotate = add(new BooleanSetting("Rotate", "Turn to the anchor before using it", true));
    private final NumberSetting speed = add(new NumberSetting("Speed", "Turn speed, degrees per tick", 60, 10, 180, 5));
    private final BooleanSetting eatingPause = add(new BooleanSetting("Eating Pause", "Wait while you eat or drink", true));

    private int placeTimer;
    private int breakTimer;

    public AutoAnchor() {
        super("AutoAnchor", "Places and sets off respawn anchors at enemies", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        placeTimer = 0;
        breakTimer = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) return;
        if (eatingPause.isEnabled() && player.isUsingItem()) return;
        if (placeTimer > 0) placeTimer--;
        if (breakTimer > 0) breakTimer--;

        Player target = mc.level.players().stream()
            .filter(p -> p != player && p.isAlive() && !p.isSpectator() && player.distanceTo(p) <= targetRange.get() && TargetFilter.allowed(p))
            .min(Comparator.comparingDouble(player::distanceTo))
            .orElse(null);
        if (target == null) return;

        BlockPos anchor = bestAnchor(target);
        if (anchor != null) {
            if (breakTimer == 0) useAnchor(anchor);
            return;
        }
        if (placeTimer > 0) return;
        int slot = PlayerInv.findHotbar(stack -> stack.is(Items.RESPAWN_ANCHOR));
        if (slot < 0) return;
        BlockHitResult hit = bestPlace(target);
        if (hit == null || !BlockPlace.aimed(hit, rotate.isEnabled(), PRIORITY, speed.getFloat(), placeRange.get())) return;
        BlockPlace.use(hit, slot, swapBack.isEnabled());
        placeTimer = placeDelay.getInt();
    }

    private void useAnchor(BlockPos anchor) {
        BlockState state = Minecraft.getInstance().level.getBlockState(anchor);
        BlockHitResult hit = BlockPlace.top(anchor);
        boolean charged = state.getValue(RespawnAnchorBlock.CHARGE) > 0;
        int slot = charged ? PlayerInv.findHotbar(stack -> !stack.is(Items.GLOWSTONE)) : PlayerInv.findHotbar(stack -> stack.is(Items.GLOWSTONE));
        if (slot < 0 || !BlockPlace.aimed(hit, rotate.isEnabled(), PRIORITY, speed.getFloat(), explodeRange.get())) return;
        BlockPlace.use(hit, slot, swapBack.isEnabled());
        breakTimer = breakDelay.getInt();
    }

    private boolean worthIt(BlockPos pos, Player target) {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 center = Vec3.atCenterOf(pos);
        float self = ExplosionDamage.damage(center, ExplosionDamage.ANCHOR, player, false, false);
        return self <= maxSelfDamage.get() && self < player.getHealth() + player.getAbsorptionAmount()
            && ExplosionDamage.damage(center, ExplosionDamage.ANCHOR, target, false, false) >= minDamage.get();
    }

    private @Nullable BlockPos bestAnchor(Player target) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eyes = mc.player.getEyePosition();
        BlockPos feet = target.blockPosition();
        BlockPos best = null;
        double bestDist = explodeRange.get() * explodeRange.get();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-4, -3, -4), feet.offset(4, 3, 4))) {
            if (!mc.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)) continue;
            double dist = eyes.distanceToSqr(Vec3.atCenterOf(pos));
            if (dist < bestDist && worthIt(pos, target)) {
                bestDist = dist;
                best = pos.immutable();
            }
        }
        return best;
    }

    private @Nullable BlockHitResult bestPlace(Player target) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eyes = mc.player.getEyePosition();
        BlockPos feet = target.blockPosition();
        BlockHitResult best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -2, -3), feet.offset(3, 2, 3))) {
            if (!mc.level.getBlockState(pos).canBeReplaced() || eyes.distanceToSqr(Vec3.atCenterOf(pos)) > placeRange.get() * placeRange.get()) continue;
            if (!mc.level.getEntities(null, new AABB(pos)).isEmpty()) continue;
            double dist = target.position().distanceToSqr(Vec3.atCenterOf(pos));
            if (dist >= bestDist || !worthIt(pos, target)) continue;
            BlockHitResult hit = BlockPlace.against(pos, placeRange.get());
            if (hit == null) continue;
            bestDist = dist;
            best = hit;
        }
        return best;
    }
}
