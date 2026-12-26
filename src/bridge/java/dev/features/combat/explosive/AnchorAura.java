package dev.features.combat.explosive;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.combat.CombatMemory;
import dev.game.entity.TargetFilter;
import dev.game.inventory.PlayerInv;
import dev.game.world.BlockPlace;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public class AnchorAura extends Module {
    private static final int ROTATION_PRIORITY = 62;
    private static final float SUICIDE_MARGIN = 2;

    private final NumberSetting targetRadius = add(new NumberSetting("Target Radius", "Players this close become targets", 8, 4, 12, 0.5));
    private final NumberSetting placeRange = add(new NumberSetting("Place Range", "Reach for placing anchors", 4.5, 3, 6, 0.1));
    private final NumberSetting detonateRange = add(new NumberSetting("Detonate Range", "Reach for charging and setting off anchors", 4.5, 1, 6, 0.1));
    private final NumberSetting minDamage = add(new NumberSetting("Min Damage", "Least blast damage to the enemy, health points", 6, 1, 20, 0.5));
    private final NumberSetting maxSelfDamage = add(new NumberSetting("Max Self Damage", "Most blast damage to you, health points", 8, 0, 20, 0.5));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Milliseconds between actions", 50, 0, 500, 10));
    private final BooleanSetting rotate = add(new BooleanSetting("Rotate", "Turn to the anchor before using it", true));
    private final BooleanSetting antiSuicide = add(new BooleanSetting("Anti Suicide", "Never set off a blast that could kill you", true));
    private final BooleanSetting render = add(new BooleanSetting("Render Position", "Highlight the spot being used", true));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0x50FFA030));

    private @Nullable LivingEntity target;
    private @Nullable BlockPos shown;
    private long shownAt;
    private long lastAction;

    public AnchorAura() {
        super("AnchorAura", "Places, charges and sets off respawn anchors at enemies", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        target = null;
        shown = null;
        lastAction = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) return;
        if (Boolean.TRUE.equals(mc.level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.RESPAWN_ANCHOR_WORKS, player.blockPosition()))) return;
        target = findTarget(player, mc.level);
        if (target == null || player.isUsingItem()) return;
        long now = System.currentTimeMillis();
        if (now - lastAction < delay.get()) return;

        BlockPos anchor = existingAnchor(player, mc.level);
        if (anchor != null) {
            show(anchor, now);
            if (useAnchor(mc.level, anchor)) lastAction = now;
            return;
        }
        int slot = PlayerInv.findHotbar(s -> s.is(Items.RESPAWN_ANCHOR));
        if (slot < 0 || PlayerInv.findHotbar(s -> s.is(Items.GLOWSTONE)) < 0) return;
        BlockHitResult place = bestPlacement(player, mc.level);
        if (place == null) return;
        BlockPos at = place.getBlockPos().relative(place.getDirection());
        show(at, now);
        if (!BlockPlace.aimed(place, rotate.isEnabled(), ROTATION_PRIORITY, 50, placeRange.get())) return;
        BlockPlace.use(place, slot, true);
        lastAction = now;
    }

    private void show(BlockPos pos, long now) {
        shown = pos;
        shownAt = now;
    }

    private @Nullable LivingEntity findTarget(LocalPlayer player, Level level) {
        double radius = targetRadius.get();
        LivingEntity remembered = CombatMemory.get().target();
        if (remembered instanceof Player p && valid(player, p, radius)) return p;
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (Player p : level.players()) {
            if (!valid(player, p, radius)) continue;
            double d = player.distanceToSqr(p);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private static boolean valid(LocalPlayer self, Player p, double radius) {
        return p != self && p.isAlive() && !p.isSpectator() && !p.isCreative() && self.distanceTo(p) <= radius && TargetFilter.allowed(p);
    }

    private float score(LocalPlayer player, BlockPos pos) {
        LivingEntity enemy = target;
        if (enemy == null) return -1;
        Vec3 blast = Vec3.atCenterOf(pos);
        float self = BlastMath.hurt(blast, BlastMath.ANCHOR_POWER, player, pos);
        if (antiSuicide.isEnabled() && self >= player.getHealth() + player.getAbsorptionAmount() - SUICIDE_MARGIN) return -1;
        float dealt = BlastMath.hurt(blast, BlastMath.ANCHOR_POWER, enemy, pos);
        boolean kills = dealt >= enemy.getHealth() + enemy.getAbsorptionAmount();
        if (self > maxSelfDamage.get() && !(kills && !antiSuicide.isEnabled())) return -1;
        if (dealt < minDamage.get() && !kills) return -1;
        return dealt;
    }

    private @Nullable BlockPos existingAnchor(LocalPlayer player, Level level) {
        Vec3 eyes = player.getEyePosition();
        double reachSq = detonateRange.get() * detonateRange.get();
        BlockPos feet = target.blockPosition();
        BlockPos best = null;
        float bestScore = -1;
        for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-4, -2, -4), feet.offset(4, 3, 4))) {
            if (!level.getBlockState(mutable).is(Blocks.RESPAWN_ANCHOR)) continue;
            if (eyes.distanceToSqr(Vec3.atCenterOf(mutable)) > reachSq) continue;
            BlockPos pos = mutable.immutable();
            float s = score(player, pos);
            if (s > bestScore) {
                bestScore = s;
                best = pos;
            }
        }
        return best;
    }

    private boolean useAnchor(Level level, BlockPos anchor) {
        BlockState state = level.getBlockState(anchor);
        boolean charged = state.getValue(RespawnAnchorBlock.CHARGE) > 0;
        int slot = charged
            ? PlayerInv.findHotbar(s -> !s.is(Items.GLOWSTONE) && !(s.getItem() instanceof BlockItem))
            : PlayerInv.findHotbar(s -> s.is(Items.GLOWSTONE));
        if (slot < 0 && charged) slot = PlayerInv.findHotbar(s -> !s.is(Items.GLOWSTONE));
        if (slot < 0) return false;
        BlockHitResult face = BlockPlace.top(anchor);
        if (!BlockPlace.aimed(face, rotate.isEnabled(), ROTATION_PRIORITY, 50, detonateRange.get())) return false;
        BlockPlace.use(face, slot, true);
        return true;
    }

    private @Nullable BlockHitResult bestPlacement(LocalPlayer player, Level level) {
        LivingEntity enemy = target;
        Vec3 eyes = player.getEyePosition();
        double range = placeRange.get();
        BlockPos feet = enemy.blockPosition();
        BlockHitResult best = null;
        float bestScore = -1;
        for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 2, 3))) {
            if (!level.getBlockState(mutable).canBeReplaced()) continue;
            if (eyes.distanceToSqr(Vec3.atCenterOf(mutable)) > range * range) continue;
            BlockPos pos = mutable.immutable();
            if (!level.getEntities(null, new AABB(pos)).isEmpty()) continue;
            float s = score(player, pos);
            if (s <= bestScore) continue;
            BlockHitResult against = BlockPlace.against(pos, range);
            if (against == null) continue;
            bestScore = s;
            best = against;
        }
        return best;
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        if (!render.isEnabled() || shown == null || target == null) return;
        long age = System.currentTimeMillis() - shownAt;
        if (age > 800) return;
        World3D.Mesh mesh = event.world.mesh(World3D.Layer.FILL);
        JapanFx.box(mesh, Vec3.atCenterOf(shown), new Vec3(0.5, 0, 0), new Vec3(0, 0.5, 0), new Vec3(0, 0, 0.5),
            Color.multiplyAlpha(color.getColor(), 1 - age / 800f));
        mesh.submit();
    }
}
