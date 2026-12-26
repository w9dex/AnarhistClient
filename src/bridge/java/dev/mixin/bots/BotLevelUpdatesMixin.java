package dev.mixin.bots;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.bots.BotManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A background bot's level notifies Minecraft.levelExtractor (the visible world's) about its block and section changes,
 * which re-meshed sections of your view and made the world flicker when a bot joined. Those calls are dropped for
 * background bot levels; the visible world's own updates pass through untouched.
 */
@Mixin(ClientLevel.class)
public abstract class BotLevelUpdatesMixin {
    private boolean ruhtles$background() {
        return BotManager.get().isBackgroundLevel((ClientLevel) (Object) this);
    }

    @WrapOperation(method = "sendBlockUpdated", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;blockChanged(Lnet/minecraft/core/BlockPos;I)V"))
    private void ruhtles$blockChanged(LevelExtractor extractor, BlockPos pos, int flags, Operation<Void> original) {
        if (!ruhtles$background()) original.call(extractor, pos, flags);
    }

    @WrapOperation(method = "setBlocksDirty", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setBlockDirty(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;)V"))
    private void ruhtles$blockDirty(LevelExtractor extractor, BlockPos pos, BlockState oldState, BlockState newState, Operation<Void> original) {
        if (!ruhtles$background()) original.call(extractor, pos, oldState, newState);
    }

    @WrapOperation(method = "setSectionDirtyWithNeighbors", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setSectionDirtyWithNeighbors(III)V"))
    private void ruhtles$sectionDirty(LevelExtractor extractor, int x, int y, int z, Operation<Void> original) {
        if (!ruhtles$background()) original.call(extractor, x, y, z);
    }

    @WrapOperation(method = "setSectionRangeDirty", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setSectionRangeDirty(IIIIII)V"))
    private void ruhtles$sectionRangeDirty(LevelExtractor extractor, int x0, int y0, int z0, int x1, int y1, int z1, Operation<Void> original) {
        if (!ruhtles$background()) original.call(extractor, x0, y0, z0, x1, y1, z1);
    }
}
