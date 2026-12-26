package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.world.BlockAim;
import dev.game.inventory.FarmKit;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public class AutoFarm extends Module {
    private static final int PRIORITY = 55;

    private enum Job { HARVEST, PLANT, BONE }

    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between two actions, give or take one", 3, 1, 10, 1));
    private final NumberSetting aimIn = add(new NumberSetting("Aim In", "How fast the look turns to the next block, degrees per tick", 45, 10, 180, 5));
    private final NumberSetting aimOut = add(new NumberSetting("Aim Out", "How fast the look glides back to the camera when the field is done, degrees per tick", 25, 5, 180, 5));
    private final BooleanSetting replant = add(new BooleanSetting("Replant", "Plants the crop back right after harvesting", true));
    private final BooleanSetting plantEmpty = add(new BooleanSetting("Plant Empty", "Also plants on empty farmland with whatever seeds you have", true));
    private final BooleanSetting autoBone = add(new BooleanSetting("Auto Bone", "Grows unripe crops with bone meal so they can be harvested at once", false));
    private final BooleanSetting stopFull = add(new BooleanSetting("Stop When Full", "No harvesting while the inventory is full, the crops would drop on the ground", true));
    private final BooleanSetting swapBack = add(new BooleanSetting("Swap Back", "Goes back to the slot you had when there is nothing left to do", true));

    private final Map<BlockPos, Item> planted = new HashMap<>();
    private final FarmKit.Verifier verifier = new FarmKit.Verifier();
    private @Nullable BlockPos target;
    private Job job = Job.HARVEST;
    private int cooldown;
    private int previousSlot = -1;

    public AutoFarm() {
        super("AutoFarm", "Harvests ripe crops and plants them again", Category.MISC);
    }

    @Override
    protected void onDisable() {
        target = null;
        verifier.clear();
        restoreSlot();
    }

    private void restoreSlot() {
        if (previousSlot >= 0 && swapBack.isEnabled()) PlayerInv.select(previousSlot);
        previousSlot = -1;
    }

    private void select(int slot) {
        if (slot < 0 || PlayerInv.inventory().getSelectedSlot() == slot) return;
        if (previousSlot < 0) previousSlot = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(slot);
    }

    private static @Nullable Item seedFor(Block crop) {
        if (crop == Blocks.WHEAT) return Items.WHEAT_SEEDS;
        if (crop == Blocks.CARROTS) return Items.CARROT;
        if (crop == Blocks.POTATOES) return Items.POTATO;
        if (crop == Blocks.BEETROOTS) return Items.BEETROOT_SEEDS;
        if (crop == Blocks.NETHER_WART) return Items.NETHER_WART;
        return null;
    }

    private static boolean ripe(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop) return seedFor(crop) != null && crop.isMaxAge(state);
        if (state.getBlock() instanceof NetherWartBlock) return state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
        return false;
    }

    private static boolean growable(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && seedFor(crop) != null && !crop.isMaxAge(state);
    }

    private @Nullable Item seedForGround(Minecraft mc, BlockPos ground) {
        BlockState state = mc.level.getBlockState(ground);
        boolean farmland = state.is(Blocks.FARMLAND);
        boolean soulSand = state.is(Blocks.SOUL_SAND);
        if (!farmland && !soulSand) return null;
        if (!mc.level.getBlockState(ground.above()).isAir()) return null;
        Item wanted = planted.get(ground);
        if (wanted != null) return hasSeed(wanted) ? wanted : null;
        if (!plantEmpty.isEnabled()) return null;
        if (soulSand) return hasSeed(Items.NETHER_WART) ? Items.NETHER_WART : null;
        for (Item seed : new Item[] {Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.BEETROOT_SEEDS}) {
            if (hasSeed(seed)) return seed;
        }
        return null;
    }

    private static boolean hasSeed(Item seed) {
        return PlayerInv.findHotbar(stack -> stack.is(seed)) >= 0;
    }

    private boolean valid(Minecraft mc, BlockPos pos, Job kind, boolean full) {
        if (verifier.skipped(pos) || verifier.waiting(pos)) return false;
        BlockState state = mc.level.getBlockState(pos);
        return switch (kind) {
            case HARVEST -> !full && ripe(state);
            case PLANT -> replant.isEnabled() && seedForGround(mc, pos) != null;
            case BONE -> autoBone.isEnabled() && growable(state) && PlayerInv.findHotbar(s -> s.is(Items.BONE_MEAL)) >= 0;
        };
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        verifier.tick();
        if (mc.gui.screen() != null || player.isUsingItem() || !player.isAlive()) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        double range = player.blockInteractionRange();
        boolean full = stopFull.isEnabled() && FarmKit.inventoryFull();
        if (full) FarmKit.notice("farm-full", "AutoFarm", "Инвентарь полон: не собираю, только сажаю", true);

        if (target != null && !valid(mc, target, job, full)) target = null;
        if (target == null) pick(mc, range, full);
        if (target == null) {
            restoreSlot();
            return;
        }

        Vec3 point = job == Job.PLANT ? BlockAim.visibleTop(target, range) : BlockAim.visiblePoint(target, range);
        if (point == null) {
            target = null;
            return;
        }
        BlockAim.aim(point, PRIORITY, aimIn.getFloat(), aimOut.getFloat());
        BlockHitResult hit = BlockAim.serverHit(range);
        if (hit == null || !hit.getBlockPos().equals(target)) return;

        switch (job) {
            case HARVEST -> {
                BlockState state = mc.level.getBlockState(target);
                Item seed = seedFor(state.getBlock());
                Block block = state.getBlock();
                mc.gameMode.startDestroyBlock(target, hit.getDirection());
                FarmKit.swing();
                if (seed != null) planted.put(target.below(), seed);
                verifier.attempted(target, s -> !s.is(block) || !ripe(s));
                if (replant.isEnabled()) {
                    target = target.below();
                    job = Job.PLANT;
                } else {
                    target = null;
                }
            }
            case PLANT -> {
                Item seed = seedForGround(mc, target);
                int slot = seed == null ? -1 : PlayerInv.findHotbar(stack -> stack.is(seed));
                if (slot >= 0 && hit.getDirection() == Direction.UP) {
                    select(slot);
                    mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
                    FarmKit.swing();
                    verifier.attempted(target.above(), s -> !s.isAir());
                }
                target = null;
            }
            case BONE -> {
                int bone = PlayerInv.findHotbar(s -> s.is(Items.BONE_MEAL));
                if (bone >= 0) {
                    select(bone);
                    mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
                    FarmKit.swing();
                }
                target = null;
            }
        }
        cooldown = Math.max(0, delay.getInt() + ThreadLocalRandom.current().nextInt(-1, 2));
    }

    private void pick(Minecraft mc, double range, boolean full) {
        LocalPlayer player = mc.player;
        Vec3 eyes = player.getEyePosition();
        BlockPos center = BlockPos.containing(eyes);
        int r = (int) Math.ceil(range);
        BlockPos best = null;
        Job bestJob = null;
        double bestScore = Double.MAX_VALUE;
        boolean seedsMissing = false;
        boolean boneMissing = false;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r - 1, -r), center.offset(r, r, r))) {
            double d = Vec3.atCenterOf(pos).distanceTo(eyes);
            if (d > range) continue;
            BlockState state = mc.level.getBlockState(pos);
            Job kind;
            if (ripe(state)) kind = Job.HARVEST;
            else if ((state.is(Blocks.FARMLAND) || state.is(Blocks.SOUL_SAND)) && mc.level.getBlockState(pos.above()).isAir()) {
                if (seedForGround(mc, pos) == null) {
                    if (replant.isEnabled() && (planted.containsKey(pos) || plantEmpty.isEnabled())) seedsMissing = true;
                    continue;
                }
                kind = Job.PLANT;
            } else if (growable(state) && autoBone.isEnabled()) {
                if (PlayerInv.findHotbar(s -> s.is(Items.BONE_MEAL)) < 0) {
                    boneMissing = true;
                    continue;
                }
                kind = Job.BONE;
            } else continue;
            double score = d + kind.ordinal() * 2;
            if (score >= bestScore || !valid(mc, pos, kind, full)) continue;
            Vec3 point = kind == Job.PLANT ? BlockAim.visibleTop(pos, range) : BlockAim.visiblePoint(pos, range);
            if (point == null) continue;
            best = pos.immutable();
            bestJob = kind;
            bestScore = score;
        }
        target = best;
        if (bestJob != null) job = bestJob;
        if (seedsMissing) FarmKit.notice("farm-seeds", "AutoFarm", "Пустые грядки, а нужных семян в хотбаре нет", false);
        if (boneMissing) FarmKit.notice("farm-bone", "AutoFarm", "Костная мука кончилась", false);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        planted.clear();
        verifier.clear();
        target = null;
        previousSlot = -1;
    }
}
