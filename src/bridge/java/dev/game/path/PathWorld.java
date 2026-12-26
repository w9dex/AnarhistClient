package dev.game.path;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PathWorld {
    public static final double SPRINT = 3.564;
    public static final double WALK = 4.633;
    public static final double JUMP = 2.5;
    public static final double PLACE = 9;
    public static final double SWIM = 9;
    public static final double INFINITY = 1e6;

    private final ClientLevel level;
    private final LocalPlayer player;
    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
    public final boolean allowBreak;
    public final boolean allowPlace;
    public final int maxFall;
    public final int blocksInHand;
    private final java.util.function.Predicate<BlockPos> protectedBlock;
    private final java.util.function.Predicate<BlockPos> noPlace;
    private final java.util.Map<BlockState, Float> progress = new java.util.HashMap<>();

    public PathWorld(boolean allowBreak, boolean allowPlace, int maxFall, int blocksInHand, java.util.function.Predicate<BlockPos> protectedBlock,
                     java.util.function.Predicate<BlockPos> noPlace) {
        Minecraft mc = Minecraft.getInstance();
        this.level = mc.level;
        this.player = mc.player;
        this.allowBreak = allowBreak;
        this.allowPlace = allowPlace && blocksInHand > 0;
        this.maxFall = maxFall;
        this.blocksInHand = blocksInHand;
        this.protectedBlock = protectedBlock;
        this.noPlace = noPlace;
    }

    public ClientLevel level() {
        return level;
    }

    public BlockState state(int x, int y, int z) {
        return level.getBlockState(scratch.set(x, y, z));
    }

    public boolean loaded(int x, int z) {
        return level.hasChunk(x >> 4, z >> 4);
    }

    public boolean passable(int x, int y, int z) {
        if (y < level.getMinY() || y >= level.getMaxY()) return false;
        if (!loaded(x, z)) return false;
        BlockState state = state(x, y, z);
        if (state.isAir()) return true;
        if (dangerous(state) || state.getBlock() instanceof WebBlock || state.getBlock() instanceof PowderSnowBlock) return false;
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) return fluid.is(FluidTags.WATER) && state.getCollisionShape(level, scratch).isEmpty();
        return state.getCollisionShape(level, scratch.set(x, y, z)).isEmpty();
    }

    public boolean water(int x, int y, int z) {
        return state(x, y, z).getFluidState().is(FluidTags.WATER);
    }

    public boolean standable(int x, int y, int z) {
        if (!loaded(x, z)) return false;
        BlockState state = state(x, y, z);
        if (state.isAir() || dangerous(state)) return false;
        if (state.getBlock() instanceof MagmaBlock) return false;
        VoxelShape shape = state.getCollisionShape(level, scratch.set(x, y, z));
        if (shape.isEmpty()) return false;
        return shape.max(net.minecraft.core.Direction.Axis.Y) >= 0.9 && shape.min(net.minecraft.core.Direction.Axis.Y) <= 0.1;
    }

    public boolean canStand(int x, int y, int z) {
        return passable(x, y, z) && passable(x, y + 1, z) && (standable(x, y - 1, z) || water(x, y, z));
    }

    public static boolean dangerous(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof BaseFireBlock || block instanceof CactusBlock || block instanceof SweetBerryBushBlock) return true;
        if (block == Blocks.LAVA || block == Blocks.MAGMA_BLOCK || block == Blocks.CAMPFIRE || block == Blocks.SOUL_CAMPFIRE
            || block == Blocks.WITHER_ROSE || block == Blocks.POINTED_DRIPSTONE) return true;
        return state.getFluidState().is(FluidTags.LAVA);
    }

    public boolean lavaAround(int x, int y, int z) {
        return state(x + 1, y, z).getFluidState().is(FluidTags.LAVA) || state(x - 1, y, z).getFluidState().is(FluidTags.LAVA)
            || state(x, y + 1, z).getFluidState().is(FluidTags.LAVA) || state(x, y, z + 1).getFluidState().is(FluidTags.LAVA)
            || state(x, y, z - 1).getFluidState().is(FluidTags.LAVA);
    }

    public double breakCost(int x, int y, int z) {
        if (passable(x, y, z)) return 0;
        if (!allowBreak || !loaded(x, z)) return INFINITY;
        BlockState state = state(x, y, z);
        BlockPos pos = new BlockPos(x, y, z);
        if (protectedBlock.test(pos) || state.hasBlockEntity()) return INFINITY;
        if (state.getDestroySpeed(level, pos) < 0 || !state.getFluidState().isEmpty()) return INFINITY;
        if (lavaAround(x, y, z)) return INFINITY;
        if (state(x, y + 1, z).getBlock() instanceof FallingBlock && !(state.getBlock() instanceof FallingBlock)) return INFINITY;
        float best = bestProgress(state, pos);
        if (best <= 0) return INFINITY;
        return Math.ceil(1 / best) + 6;
    }

    private float bestProgress(BlockState state, BlockPos pos) {
        Float cached = progress.get(state);
        if (cached != null) return cached;
        var inventory = player.getInventory();
        int selected = inventory.getSelectedSlot();
        float best = 0;
        for (int slot = 0; slot < 9; slot++) {
            inventory.setSelectedSlot(slot);
            best = Math.max(best, state.getDestroyProgress(player, level, pos));
        }
        inventory.setSelectedSlot(selected);
        progress.put(state, best);
        return best;
    }

    public boolean canPlaceAt(int x, int y, int z) {
        if (!allowPlace || !loaded(x, z)) return false;
        if (noPlace.test(new BlockPos(x, y, z))) return false;
        BlockState state = state(x, y, z);
        if (!state.canBeReplaced() || dangerous(state)) return false;
        for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.values()) {
            BlockState neighbour = state(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ());
            if (!neighbour.canBeReplaced()) return true;
        }
        return false;
    }
}
