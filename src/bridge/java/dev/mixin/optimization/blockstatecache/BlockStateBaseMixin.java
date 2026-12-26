package dev.mixin.optimization.blockstatecache;

import dev.optimization.ParallelStates;
import dev.optimization.impl.BlockStateCacheImpl;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Shadow
    protected abstract BlockState asState();

    @Inject(method = "initCache", at = @At("HEAD"), cancellable = true)
    public void cacheStateHead(CallbackInfo ci) {
        if (ParallelStates.defer(asState())) {
            ci.cancel();
            return;
        }
        BlockStateCacheImpl.deduplicateCachePre(asState());
    }

    @Inject(method = "initCache", at = @At("TAIL"))
    public void cacheStateTail(CallbackInfo ci) {
        BlockStateCacheImpl.deduplicateCachePost(asState());
    }
}
