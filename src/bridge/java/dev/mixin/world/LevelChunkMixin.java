package dev.mixin.world;

import dev.boot.Ruhtles;
import dev.core.event.world.BlockUpdateEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    @Shadow @Final private Level level;

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void onSetBlockState(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> cir) {
        BlockState oldState = cir.getReturnValue();

        if (oldState != null && oldState != state && level.isClientSide() && Ruhtles.EVENT_BUS.isListening(BlockUpdateEvent.class)) {
            Ruhtles.EVENT_BUS.post(BlockUpdateEvent.get(pos.immutable(), oldState, state));
        }
    }
}
