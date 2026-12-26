package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.world.BlockAim;
import dev.game.inventory.FarmKit;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class LeafCutter extends Module {
    private static final int PRIORITY = 55;
    private static final int TREE_LIMIT = 400;
    private static final List<Item> SAPLINGS = List.of(Items.BIRCH_SAPLING, Items.SPRUCE_SAPLING, Items.OAK_SAPLING,
        Items.JUNGLE_SAPLING, Items.ACACIA_SAPLING, Items.CHERRY_SAPLING);

    private final ModeSetting mode = add(new ModeSetting("Mode", "Leaves: only cuts leaves around you. Trees: plants, grows with bone meal and cuts whole trees, again and again", "Leaves", List.of("Leaves", "Trees")));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between two actions, give or take one", 3, 1, 10, 1));
    private final NumberSetting aimIn = add(new NumberSetting("Aim In", "How fast the look turns to the next block, degrees per tick", 45, 10, 180, 5));
    private final NumberSetting aimOut = add(new NumberSetting("Aim Out", "How fast the look glides back to the camera when it is done, degrees per tick", 25, 5, 180, 5));
    private final BooleanSetting autoBone = add(new BooleanSetting("Auto Bone", "Grows the sapling at once with bone meal", true).visibleWhen(() -> mode.is("Trees")));
    private final BooleanSetting autoPlant = add(new BooleanSetting("Auto Plant", "Plants a new sapling when the spot is empty", true).visibleWhen(() -> mode.is("Trees")));
    private final BooleanSetting cutLeaves = add(new BooleanSetting("Cut Leaves", "Also cuts the tree's leaves, not only the ones in the way of the logs", true).visibleWhen(() -> mode.is("Trees")));
    private final NumberSetting limit = add(new NumberSetting("Daily Limit", "Stops after this many leaves today, 0 for no limit", 0, 0, 5000, 50));
    private final BooleanSetting naturalOnly = add(new BooleanSetting("Natural Only", "Only leaves that grew on trees, not ones players placed", false).visibleWhen(() -> mode.is("Leaves")));
    private final NumberSetting saveTools = add(new NumberSetting("Save Tools", "Never uses a tool with this many uses or fewer left", 5, 0, 100, 1));
    private final BooleanSetting stopFull = add(new BooleanSetting("Stop When Full", "Stops when there is no room left in the inventory", true));
    private final BooleanSetting swapBack = add(new BooleanSetting("Swap Back", "Goes back to the slot you had when there is nothing left to do", true));

    private final FarmKit.Verifier verifier = new FarmKit.Verifier();
    private @Nullable BlockPos target;
    private @Nullable BlockPos spot;
    private int cooldown;
    private int previousSlot = -1;
    private int cutToday;
    private LocalDate day = LocalDate.now();

    public LeafCutter() {
        super("LeafCutter", "Cuts leaves, or plants, grows and cuts whole trees", Category.MISC);
    }

    @Override
    protected void onDisable() {
        stopMining();
        target = null;
        spot = null;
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

    private void stopMining() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null && mc.gameMode.isDestroying()) mc.gameMode.stopDestroyBlock();
    }

    private boolean wantedLeaf(BlockState state) {
        if (!state.is(BlockTags.LEAVES)) return false;
        return !naturalOnly.isEnabled() || !state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT);
    }

    private int saplingSlot() {
        for (Item sapling : SAPLINGS) {
            int slot = PlayerInv.findHotbar(stack -> stack.is(sapling));
            if (slot >= 0) return slot;
        }
        return -1;
    }

    private static int boneSlot() {
        return PlayerInv.findHotbar(stack -> stack.is(Items.BONE_MEAL));
    }

    private int toolFor(BlockState state) {
        int min = saveTools.getInt();
        if (state.is(BlockTags.LEAVES)) {
            int shears = PlayerInv.findHotbar(stack -> stack.is(Items.SHEARS) && FarmKit.safe(stack, min));
            if (shears >= 0) return shears;
        }
        return FarmKit.bestTool(state, min, stack -> true);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        verifier.tick();
        if (mc.gui.screen() != null || player.isUsingItem() || !player.isAlive()) {
            stopMining();
            return;
        }
        if (!LocalDate.now().equals(day)) {
            day = LocalDate.now();
            cutToday = 0;
        }
        if (limit.getInt() > 0 && cutToday >= limit.getInt()) {
            FarmKit.notice("leaf-limit", "LeafCutter", "Дневной лимит листвы набран: " + cutToday, false);
            idle();
            return;
        }
        if (stopFull.isEnabled() && FarmKit.inventoryFull()) {
            FarmKit.notice("leaf-full", "LeafCutter", "Инвентарь полон, жду места", true);
            idle();
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        double range = player.blockInteractionRange();
        if (mode.is("Trees")) trees(mc, player, range);
        else leaves(mc, player, range);
    }

    private void idle() {
        stopMining();
        target = null;
        restoreSlot();
    }

    private void leaves(Minecraft mc, LocalPlayer player, double range) {
        if (PlayerInv.findHotbar(stack -> stack.is(Items.SHEARS) && FarmKit.safe(stack, saveTools.getInt())) < 0) {
            FarmKit.notice("leaf-shears", "LeafCutter", "Нет ножниц (или они почти сломаны)", true);
            idle();
            return;
        }
        if (target != null && (!wantedLeaf(mc.level.getBlockState(target)) || verifier.skipped(target))) target = null;
        if (target == null) target = pickNear(mc, range, pos -> wantedLeaf(mc.level.getBlockState(pos)));
        if (target == null) {
            idle();
            return;
        }
        breakBlock(mc, player, target, range);
    }

    private void trees(Minecraft mc, LocalPlayer player, double range) {
        if (spot != null && !spotUsable(mc, spot, range)) spot = null;
        if (spot == null) spot = findSpot(mc, player, range);
        if (spot == null) {
            FarmKit.notice("tree-spot", "LeafCutter", "Нет места для дерева рядом: нужна земля, 7 блоков воздуха над ней и не под тобой", true);
            idle();
            return;
        }
        BlockPos above = spot.above();
        BlockState aboveState = mc.level.getBlockState(above);

        if (aboveState.isAir()) {
            if (cutRest(mc, player, range)) return;
            plant(mc, player, range);
        } else if (aboveState.getBlock() instanceof SaplingBlock) {
            grow(mc, player, range, above);
        } else if (aboveState.is(BlockTags.LOGS)) {
            cutTree(mc, player, range, above);
        } else {
            spot = null;
        }
    }

    private void plant(Minecraft mc, LocalPlayer player, double range) {
        if (!autoPlant.isEnabled()) {
            idle();
            return;
        }
        if (verifier.waiting(spot.above())) return;
        int sapling = saplingSlot();
        if (sapling < 0) {
            FarmKit.notice("tree-sapling", "LeafCutter", "Нет саженцев в хотбаре (дуб, берёза, ель, джунгли, акация, вишня)", true);
            idle();
            return;
        }
        Vec3 point = BlockAim.visibleTop(spot, range);
        if (point == null) {
            spot = null;
            return;
        }
        BlockAim.aim(point, PRIORITY, aimIn.getFloat(), aimOut.getFloat());
        BlockHitResult hit = BlockAim.serverHit(range);
        if (hit == null || !hit.getBlockPos().equals(spot) || hit.getDirection() != Direction.UP) return;
        select(sapling);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        FarmKit.swing();
        verifier.attempted(spot.above(), state -> !state.isAir());
        rest();
    }

    private void grow(Minecraft mc, LocalPlayer player, double range, BlockPos sapling) {
        if (!autoBone.isEnabled()) {
            idle();
            return;
        }
        int bone = boneSlot();
        if (bone < 0) {
            boolean dark = mc.level.getMaxLocalRawBrightness(sapling.above()) < 9;
            FarmKit.notice("tree-bone", "LeafCutter", dark ? "Нет костной муки, а света мало: саженец сам не вырастет"
                : "Нет костной муки, жду пока саженец вырастет сам", true);
            idle();
            return;
        }
        Vec3 point = BlockAim.visiblePoint(sapling, range);
        if (point == null) {
            spot = null;
            return;
        }
        BlockAim.aim(point, PRIORITY, aimIn.getFloat(), aimOut.getFloat());
        BlockHitResult hit = BlockAim.serverHit(range);
        if (hit == null || !hit.getBlockPos().equals(sapling)) return;
        select(bone);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        FarmKit.swing();
        rest();
    }

    private void cutTree(Minecraft mc, LocalPlayer player, double range, BlockPos root) {
        Set<BlockPos> tree = scanTree(mc, root);
        if (!work(mc, player, range, tree)) {
            FarmKit.notice("tree-reach", "LeafCutter", "Не достать " + tree.size() + " блоков дерева, подойди ближе", true);
            idle();
        }
    }

    private boolean cutRest(Minecraft mc, LocalPlayer player, double range) {
        if (!cutLeaves.isEnabled()) return false;
        BlockPos center = spot.above();
        Set<BlockPos> rest = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-3, 0, -3), center.offset(3, 9, 3))) {
            BlockState state = mc.level.getBlockState(pos);
            if (state.is(BlockTags.LEAVES) && !(state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT))) rest.add(pos.immutable());
        }
        return !rest.isEmpty() && work(mc, player, range, rest);
    }

    private boolean work(Minecraft mc, LocalPlayer player, double range, Set<BlockPos> blocks) {
        if (target != null && (!blocks.contains(target) || verifier.skipped(target) || BlockAim.visiblePoint(target, range) == null)) {
            stopMining();
            target = null;
        }
        if (target == null) {
            target = pickFrom(mc, player, range, blocks, true);
            if (target == null) target = pickFrom(mc, player, range, blocks, false);
        }
        if (target == null) return false;
        breakBlock(mc, player, target, range);
        return true;
    }

    private @Nullable BlockPos pickFrom(Minecraft mc, LocalPlayer player, double range, Set<BlockPos> blocks, boolean logs) {
        Vec3 eyes = player.getEyePosition();
        Vec3 look = player.getViewVector(1);
        boolean anyLog = false;
        for (BlockPos pos : blocks) if (mc.level.getBlockState(pos).is(BlockTags.LOGS)) anyLog = true;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos pos : blocks) {
            BlockState state = mc.level.getBlockState(pos);
            boolean isLog = state.is(BlockTags.LOGS);
            if (isLog != logs || verifier.skipped(pos) || verifier.waiting(pos)) continue;
            if (!isLog && !cutLeaves.isEnabled() && !anyLog) continue;
            Vec3 c = Vec3.atCenterOf(pos);
            double d = c.distanceTo(eyes);
            if (d > range) continue;
            double score = d + (1 - c.subtract(eyes).normalize().dot(look)) * 4;
            if (score >= bestScore || BlockAim.visiblePoint(pos, range) == null) continue;
            best = pos.immutable();
            bestScore = score;
        }
        return best;
    }

    private static Set<BlockPos> scanTree(Minecraft mc, BlockPos root) {
        Set<BlockPos> logs = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(root);
        logs.add(root);
        while (!queue.isEmpty() && logs.size() < TREE_LIMIT) {
            BlockPos pos = queue.poll();
            for (BlockPos next : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 1, 1))) {
                if (Math.abs(next.getX() - root.getX()) > 6 || Math.abs(next.getZ() - root.getZ()) > 6 || next.getY() - root.getY() > 30) continue;
                if (logs.contains(next) || !mc.level.getBlockState(next).is(BlockTags.LOGS)) continue;
                BlockPos immutable = next.immutable();
                logs.add(immutable);
                queue.add(immutable);
            }
        }
        Set<BlockPos> tree = new HashSet<>(logs);
        ArrayDeque<BlockPos> leafQueue = new ArrayDeque<>(logs);
        java.util.Map<BlockPos, Integer> depth = new java.util.HashMap<>();
        for (BlockPos log : logs) depth.put(log, 0);
        while (!leafQueue.isEmpty() && tree.size() < TREE_LIMIT) {
            BlockPos pos = leafQueue.poll();
            int d = depth.get(pos);
            if (d >= 4) continue;
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (depth.containsKey(next)) continue;
                BlockState state = mc.level.getBlockState(next);
                if (!state.is(BlockTags.LEAVES) || state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT)) continue;
                depth.put(next, d + 1);
                tree.add(next);
                leafQueue.add(next);
            }
        }
        return tree;
    }

    private boolean spotUsable(Minecraft mc, BlockPos ground, double range) {
        BlockState groundState = mc.level.getBlockState(ground);
        if (!groundState.is(BlockTags.SUPPORTS_VEGETATION)) return false;
        BlockState above = mc.level.getBlockState(ground.above());
        if (above.getBlock() instanceof SaplingBlock || above.is(BlockTags.LOGS)) return true;
        if (!above.isAir() && !above.is(BlockTags.LEAVES)) return false;
        LocalPlayer player = mc.player;
        double dx = player.getX() - (ground.getX() + 0.5);
        double dz = player.getZ() - (ground.getZ() + 0.5);
        if (dx * dx + dz * dz < 1.6 * 1.6) return false;
        for (int y = 1; y <= 7; y++) {
            BlockState state = mc.level.getBlockState(ground.above(y));
            if (!state.isAir() && !state.is(BlockTags.LEAVES)) return false;
        }
        return BlockAim.visibleTop(ground, range) != null;
    }

    private @Nullable BlockPos findSpot(Minecraft mc, LocalPlayer player, double range) {
        Vec3 eyes = player.getEyePosition();
        BlockPos center = BlockPos.containing(eyes);
        int r = (int) Math.ceil(range);
        BlockPos best = null;
        int bestRank = Integer.MAX_VALUE;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r - 2, -r), center.offset(r, 1, r))) {
            double d = Vec3.atCenterOf(pos).distanceTo(eyes);
            if (d > range) continue;
            BlockState above = mc.level.getBlockState(pos.above());
            int rank = above.is(BlockTags.LOGS) ? 0 : above.getBlock() instanceof SaplingBlock ? 1 : 2;
            if (rank > bestRank || rank == bestRank && d >= bestDistance) continue;
            if (rank < 2 && !mc.level.getBlockState(pos).is(BlockTags.SUPPORTS_VEGETATION)) continue;
            if (rank == 2 && !spotUsable(mc, pos, range)) continue;
            best = pos.immutable();
            bestRank = rank;
            bestDistance = d;
        }
        return best;
    }

    private @Nullable BlockPos pickNear(Minecraft mc, double range, java.util.function.Predicate<BlockPos> filter) {
        LocalPlayer player = mc.player;
        Vec3 eyes = player.getEyePosition();
        Vec3 look = player.getViewVector(1);
        BlockPos center = BlockPos.containing(eyes);
        int r = (int) Math.ceil(range);
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            Vec3 c = Vec3.atCenterOf(pos);
            double d = c.distanceTo(eyes);
            if (d > range || verifier.skipped(pos) || verifier.waiting(pos) || !filter.test(pos)) continue;
            double score = d + (1 - c.subtract(eyes).normalize().dot(look)) * 4;
            if (score >= bestScore || BlockAim.visiblePoint(pos, range) == null) continue;
            best = pos.immutable();
            bestScore = score;
        }
        return best;
    }

    private void breakBlock(Minecraft mc, LocalPlayer player, BlockPos pos, double range) {
        BlockState state = mc.level.getBlockState(pos);
        Vec3 point = BlockAim.visiblePoint(pos, range);
        if (point == null) {
            stopMining();
            target = null;
            return;
        }
        int tool = toolFor(state);
        if (state.is(BlockTags.LOGS) && tool < 0) {
            FarmKit.notice("tree-axe", "LeafCutter", "Нет топора (или он почти сломан), рублю рукой", false);
        }
        BlockAim.aim(point, PRIORITY, aimIn.getFloat(), aimOut.getFloat());
        BlockHitResult hit = BlockAim.serverHit(range);
        if (hit == null || !hit.getBlockPos().equals(pos)) {
            if (mc.gameMode.isDestroying()) stopMining();
            return;
        }
        if (tool >= 0) select(tool);
        else if (!FarmKit.safe(player.getMainHandItem(), saveTools.getInt())) select(PlayerInv.findHotbar(ItemStack::isEmpty));
        boolean leaf = state.is(BlockTags.LEAVES);
        mc.gameMode.continueDestroyBlock(pos, hit.getDirection());
        FarmKit.swing();
        if (mc.level.getBlockState(pos).isAir()) {
            verifier.attempted(pos, s -> s.isAir() || !s.is(state.getBlock()));
            if (leaf) cutToday++;
            target = null;
            rest();
        }
    }

    private void rest() {
        cooldown = Math.max(0, delay.getInt() + ThreadLocalRandom.current().nextInt(-1, 2));
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        target = null;
        spot = null;
        previousSlot = -1;
        verifier.clear();
    }
}
