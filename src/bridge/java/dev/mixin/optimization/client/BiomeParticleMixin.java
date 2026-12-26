package dev.mixin.optimization.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimization.ClientBrains;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientLevel.class)
public abstract class BiomeParticleMixin {
    @WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/state/BlockState;isCollisionShapeFullBlock(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean ruhtles$rollFirst(BlockState state, BlockGetter level, BlockPos pos, Operation<Boolean> original) {
        return ((ClientLevel) (Object) this).getRandom().nextFloat() > ClientBrains.highestParticleChance() || original.call(state, level, pos);
    }
}
