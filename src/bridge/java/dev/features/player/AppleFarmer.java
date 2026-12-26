package dev.features.player;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.game.ChatUtil;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationUtil;
import dev.game.world.BlockAim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import dev.game.inventory.FarmKit;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Ported from White's AppleFarmer: plants an oak sapling two blocks ahead, bonemeals it, clears the tree (leaves first, logs last) and repeats. */
public class AppleFarmer extends Module {
    private static final int PRIORITY = 55;
    private static final float AIM_SPEED = 65f;
    private static final int PLANT_DISTANCE = 2;
    private static final int TREE_SCAN_RADIUS = 4;
    private static final int TREE_SCAN_HEIGHT = 8;

    private final NumberSetting range = add(new NumberSetting("Range", "How far blocks of the tree can be broken", 4.5, 3, 4.5, 0.1));

    private enum FarmState { FIND_SPOT, PLACE, BONEMEAL, SCAN_TREE, BREAKING }

    private FarmState currentState = FarmState.FIND_SPOT;
    private BlockPos targetPos;
    private final List<BlockPos> blocksToMine = new ArrayList<>();
    private Direction farmFacing = Direction.NORTH;
    private BlockPos breakingBlock;
    private int timer;
    private int refillTimer;

    public AppleFarmer() {
        super("AppleFarmer", "Grows oak trees with bone meal and chops them for apples", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        currentState = FarmState.FIND_SPOT;
        targetPos = null;
        blocksToMine.clear();
        breakingBlock = null;
        refillTimer = 0;
        timer = 0;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) farmFacing = player.getDirection();
    }

    @Override
    protected void onDisable() {
        RotationProcess.get().stopRotation(PRIORITY);
        breakingBlock = null;
        blocksToMine.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        if (++refillTimer > 4) {
            handleAutoRefill(mc);
            refillTimer = 0;
        }

        timer++;
        if (currentState != FarmState.BREAKING && timer < 2) return;

        switch (currentState) {
            case FIND_SPOT -> handleFindSpot(mc);
            case PLACE -> handlePlace(mc);
            case BONEMEAL -> handleBonemeal(mc);
            case SCAN_TREE -> handleScanTree(mc);
            case BREAKING -> handleBreaking(mc);
        }
    }

    private void handleFindSpot(Minecraft mc) {
        LocalPlayer player = mc.player;
        farmFacing = player.getDirection();
        BlockPos playerPos = player.blockPosition();
        BlockPos gapPos = playerPos.relative(farmFacing);
        BlockPos plantPos = playerPos.relative(farmFacing, PLANT_DISTANCE);
        BlockState plantState = mc.level.getBlockState(plantPos);

        if (!isSpaceClear(mc, gapPos) || !isSpaceClear(mc, gapPos.above())) {
            ChatUtil.error("[AppleFarmer] Между вами и местом посадки должен быть свободный блок");
            toggle();
            timer = 0;
            return;
        }
        if (plantState.is(Blocks.OAK_SAPLING)) {
            targetPos = plantPos;
            currentState = FarmState.BONEMEAL;
            timer = 0;
            return;
        }
        if (isFarmLog(plantState)) {
            targetPos = plantPos;
            currentState = FarmState.SCAN_TREE;
            timer = 0;
            return;
        }
        BlockPos soilPos = plantPos.below();
        if (isValidSoil(mc, soilPos) && plantState.canBeReplaced()) {
            targetPos = soilPos.above();
            currentState = FarmState.PLACE;
        } else {
            ChatUtil.error("[AppleFarmer] Встаньте напротив места посадки: земля должна быть через один блок перед вами");
            toggle();
        }
        timer = 0;
    }

    private void handlePlace(Minecraft mc) {
        if (targetPos == null) {
            currentState = FarmState.FIND_SPOT;
            return;
        }
        BlockState state = mc.level.getBlockState(targetPos);
        if (state.is(Blocks.OAK_SAPLING)) {
            currentState = FarmState.BONEMEAL;
            timer = 0;
            return;
        }
        if (!state.canBeReplaced()) {
            currentState = FarmState.FIND_SPOT;
            timer = 0;
            return;
        }
        int saplingSlot = findItemSlot(mc, Items.OAK_SAPLING);
        if (saplingSlot == -1) {
            ChatUtil.error("[AppleFarmer] Нет саженцев");
            toggle();
            return;
        }
        if (!rotateTo(mc, getHitVec(targetPos.below(), Direction.UP))) return;

        int oldSlot = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(saplingSlot);
        interactBlock(mc, targetPos.below());
        mc.player.getInventory().setSelectedSlot(oldSlot);

        currentState = FarmState.BONEMEAL;
        timer = 0;
    }

    private void handleBonemeal(Minecraft mc) {
        if (targetPos == null) return;
        BlockState state = mc.level.getBlockState(targetPos);
        if (isFarmLog(state)) {
            currentState = FarmState.SCAN_TREE;
            return;
        }
        if (state.canBeReplaced()) {
            currentState = FarmState.PLACE;
            return;
        }
        if (!state.is(Blocks.OAK_SAPLING)) {
            currentState = FarmState.FIND_SPOT;
            return;
        }

        int boneMealSlot = findItemSlot(mc, Items.BONE_MEAL);
        if (boneMealSlot == -1) {
            if (pullBoneMealFromInventory(mc)) {
                boneMealSlot = mc.player.getInventory().getSelectedSlot();
            } else {
                ChatUtil.error("[AppleFarmer] Нет костной муки");
                toggle();
                return;
            }
        }
        if (!rotateTo(mc, getHitVec(targetPos, Direction.UP))) return;

        int oldSlot = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(boneMealSlot);
        interactBlock(mc, targetPos);
        mc.player.getInventory().setSelectedSlot(oldSlot);
        timer = 0;
    }

    private void handleScanTree(Minecraft mc) {
        blocksToMine.clear();
        BlockPos root = targetPos;
        if (root == null) {
            currentState = FarmState.FIND_SPOT;
            return;
        }
        for (int x = -TREE_SCAN_RADIUS; x <= TREE_SCAN_RADIUS; x++) {
            for (int y = 0; y <= TREE_SCAN_HEIGHT; y++) {
                for (int z = -TREE_SCAN_RADIUS; z <= TREE_SCAN_RADIUS; z++) {
                    BlockPos p = root.offset(x, y, z);
                    if (isFarmTreeBlock(mc.level.getBlockState(p)) && isWithinReach(mc, p)) blocksToMine.add(p);
                }
            }
        }
        if (blocksToMine.isEmpty()) {
            currentState = FarmState.PLACE;
            return;
        }
        blocksToMine.sort((a, b) -> compareTreeBlocks(mc, a, b));
        breakingBlock = null;
        currentState = FarmState.BREAKING;
    }

    private void handleBreaking(Minecraft mc) {
        blocksToMine.removeIf(pos -> !isFarmTreeBlock(mc.level.getBlockState(pos)) || !isWithinReach(mc, pos));
        if (blocksToMine.isEmpty()) {
            currentState = FarmState.PLACE;
            breakingBlock = null;
            return;
        }
        BlockPos currentBlock = findNextMineableBlock(mc);
        if (currentBlock == null) {
            currentState = FarmState.SCAN_TREE;
            breakingBlock = null;
            timer = 0;
            return;
        }
        BlockState state = mc.level.getBlockState(currentBlock);
        BlockHitResult hit = raycastTarget(mc, currentBlock);
        if (hit == null) {
            breakingBlock = null;
            return;
        }
        if (isFarmLog(state)) switchToBestTool(mc, true);
        else if (isFarmLeaf(state)) switchToBestTool(mc, false);

        if (!rotateTo(mc, hit.getLocation())) return;

        if (!currentBlock.equals(breakingBlock)) {
            mc.gameMode.startDestroyBlock(currentBlock, hit.getDirection());
            breakingBlock = currentBlock;
        } else {
            mc.gameMode.continueDestroyBlock(currentBlock, hit.getDirection());
        }
        FarmKit.swing();
    }

    private void interactBlock(Minecraft mc, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(getHitVec(pos, Direction.UP), Direction.UP, pos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        FarmKit.swing();
    }

    /** Submits the aim and reports whether the server-side look is already within 6 degrees of it. */
    private boolean rotateTo(Minecraft mc, Vec3 point) {
        LocalPlayer player = mc.player;
        Rotation target = RotationUtil.toLocation(player.getEyePosition(), point);
        BlockAim.aimRotation(target, PRIORITY, AIM_SPEED, AIM_SPEED);
        RotationProcess process = RotationProcess.get();
        Rotation current = process.isRotating() ? process.getServerRotation() : Rotation.fromPlayer(player);
        return current.distanceTo(target) <= 6.0F;
    }

    private static Vec3 getHitVec(BlockPos pos, Direction side) {
        return new Vec3(
            pos.getX() + 0.5 + side.getStepX() * 0.5,
            pos.getY() + 0.5 + side.getStepY() * 0.5,
            pos.getZ() + 0.5 + side.getStepZ() * 0.5);
    }

    private static boolean isValidSoil(Minecraft mc, BlockPos pos) {
        Block block = mc.level.getBlockState(pos).getBlock();
        return block == Blocks.GRASS_BLOCK || block == Blocks.DIRT || block == Blocks.COARSE_DIRT || block == Blocks.PODZOL;
    }

    private static boolean isSpaceClear(Minecraft mc, BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced();
    }

    private static boolean isFarmTreeBlock(BlockState state) {
        return isFarmLog(state) || isFarmLeaf(state);
    }

    private static boolean isFarmLog(BlockState state) {
        return state.is(Blocks.OAK_LOG);
    }

    private static boolean isFarmLeaf(BlockState state) {
        return state.is(Blocks.OAK_LEAVES);
    }

    private boolean isWithinReach(Minecraft mc, BlockPos pos) {
        double reach = Math.min(range.getFloat(), 4.5f);
        return mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= reach * reach;
    }

    private int compareTreeBlocks(Minecraft mc, BlockPos first, BlockPos second) {
        BlockState firstState = mc.level.getBlockState(first);
        BlockState secondState = mc.level.getBlockState(second);
        int firstGroup = getBreakGroup(first, firstState);
        int secondGroup = getBreakGroup(second, secondState);
        if (firstGroup != secondGroup) return Integer.compare(firstGroup, secondGroup);
        if (isFarmLog(firstState) && isFarmLog(secondState)) return Integer.compare(first.getY(), second.getY());
        int firstDepth = getDepthFromPlayerSide(first);
        int secondDepth = getDepthFromPlayerSide(second);
        if (firstDepth != secondDepth) return Integer.compare(secondDepth, firstDepth);
        int yCompare = Integer.compare(first.getY(), second.getY());
        if (yCompare != 0) return yCompare;
        Vec3 feet = mc.player.position();
        return Double.compare(first.distToCenterSqr(feet), second.distToCenterSqr(feet));
    }

    private int getBreakGroup(BlockPos pos, BlockState state) {
        if (isFarmLog(state)) return 3;
        int depth = getDepthFromPlayerSide(pos);
        if (depth > 0) return 0;
        if (depth == 0) return 1;
        return 2;
    }

    private int getDepthFromPlayerSide(BlockPos pos) {
        if (targetPos == null) return 0;
        Direction playerSide = farmFacing.getOpposite();
        int dx = pos.getX() - targetPos.getX();
        int dz = pos.getZ() - targetPos.getZ();
        return dx * playerSide.getStepX() + dz * playerSide.getStepZ();
    }

    private BlockPos findNextMineableBlock(Minecraft mc) {
        for (BlockPos pos : blocksToMine) {
            if (raycastTarget(mc, pos) != null) return pos;
        }
        return null;
    }

    private static BlockHitResult raycastTarget(Minecraft mc, BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        double[] offsets = {0.5, 0.2, 0.8};
        for (double x : offsets) {
            for (double y : offsets) {
                for (double z : offsets) {
                    Vec3 target = new Vec3(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
                    BlockHitResult hit = mc.level.clip(new ClipContext(eye, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
                    if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) return hit;
                }
            }
        }
        return null;
    }

    private static int findItemSlot(Minecraft mc, Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private static void switchToBestTool(Minecraft mc, boolean isAxe) {
        ItemStack current = mc.player.getMainHandItem();
        if (isAxe && current.is(ItemTags.AXES)) return;
        if (!isAxe && current.is(ItemTags.HOES)) return;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            if (isAxe ? stack.is(ItemTags.AXES) : stack.is(ItemTags.HOES)) {
                mc.player.getInventory().setSelectedSlot(i);
                return;
            }
        }
    }

    private static boolean pullBoneMealFromInventory(Minecraft mc) {
        for (int i = 9; i < 36; i++) {
            if (mc.player.getInventory().getItem(i).is(Items.BONE_MEAL)) {
                mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, i,
                    mc.player.getInventory().getSelectedSlot(), ContainerInput.SWAP, mc.player);
                return true;
            }
        }
        return false;
    }

    private void handleAutoRefill(Minecraft mc) {
        for (int i = 0; i < 9; i++) {
            ItemStack hotbar = mc.player.getInventory().getItem(i);
            boolean isTarget = hotbar.is(Items.BONE_MEAL) || hotbar.is(Items.OAK_SAPLING);
            if (!isTarget || hotbar.getCount() >= 64) continue;
            int bestSlot = -1;
            int bestCount = hotbar.getCount();
            for (int inv = 9; inv < 36; inv++) {
                ItemStack stack = mc.player.getInventory().getItem(inv);
                if (stack.getItem() == hotbar.getItem() && stack.getCount() > bestCount) {
                    bestSlot = inv;
                    bestCount = stack.getCount();
                    if (bestCount == 64) break;
                }
            }
            if (bestSlot != -1) {
                mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, bestSlot, i, ContainerInput.SWAP, mc.player);
                refillTimer = 0;
                return;
            }
        }
    }
}
