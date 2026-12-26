package dev.features.warden;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import java.util.*;

final class WardenTargets {
    final Map<BlockPos, Long> retry = new HashMap<>();

    static boolean container(Minecraft mc, BlockPos pos) {
        var block = mc.level.getBlockState(pos).getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock;
    }

    static BlockPos partner(Minecraft mc, BlockPos pos) {
        var state = mc.level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
            ? pos.relative(ChestBlock.getConnectedDirection(state)) : pos;
    }

    BlockPos find(Minecraft mc, AutoWarden mod, boolean deposit, long tick) {
        retry.values().removeIf(until -> until <= tick);
        var marks = mod.marks.here(mc);
        var storage = new HashSet<BlockPos>();
        var candidates = new ArrayList<BlockPos>();
        for (var mark : marks) {
            if (mark.storage()) {
                storage.add(mark.pos());
                storage.add(partner(mc, mark.pos()));
            }
            if (mark.storage() == deposit) candidates.add(mark.pos());
        }
        var feet = mc.player.blockPosition();
        if (!deposit && mod.mode.is("auto")) {
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-10,-4,-10), feet.offset(10,4,10))) {
                if (mc.level.getBlockState(pos).getBlock() instanceof ChestBlock) candidates.add(pos.immutable());
            }
        }
        return candidates.stream().filter(pos -> deposit || !storage.contains(pos))
            .filter(pos -> !retry.containsKey(pos) && !retry.containsKey(partner(mc,pos)) && container(mc,pos))
            .min(Comparator.comparingDouble(feet::distSqr)).orElse(null);
    }
}
