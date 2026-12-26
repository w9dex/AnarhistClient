package dev.mixin.optimization.alloc;

import dev.mixin.optimization.accessors.LevelRandomAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLevel.class)
public abstract class RandomTickPosMixin {
    @Unique
    private final BlockPos.MutableBlockPos ruhtles$tickPos = new BlockPos.MutableBlockPos();

    @Redirect(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getBlockRandomPos(IIII)Lnet/minecraft/core/BlockPos;", ordinal = 1))
    private BlockPos ruhtles$reusePos(ServerLevel level, int x, int y, int z, int yMask) {
        LevelRandomAccess random = (LevelRandomAccess) level;
        int next = random.getRandValue() * 3 + 1013904223;
        random.setRandValue(next);
        int val = next >> 2;
        return ruhtles$tickPos.set(x + (val & 15), y + (val >> 16 & yMask), z + (val >> 8 & 15));
    }

    @ModifyArg(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private BlockPos ruhtles$blockTickPos(BlockPos pos) {
        return pos.immutable();
    }

    @ModifyArg(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private BlockPos ruhtles$fluidTickPos(BlockPos pos) {
        return pos.immutable();
    }
}
