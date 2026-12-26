package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.BlockEntityMemo;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockEntityRenderState.class)
public abstract class BlockLightMemoMixin {
    @WrapOperation(method = "extractBase",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/LightCoordsUtil;getLightCoords(Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/core/BlockPos;)I"))
    private static int ruhtles$lightOncePerTick(BlockAndLightGetter level, BlockPos pos, Operation<Integer> original, BlockEntity blockEntity,
                                                BlockEntityRenderState state, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        if (!Optimization.running() || !(level instanceof Level world)) return original.call(level, pos);
        BlockEntityMemo memo = (BlockEntityMemo) blockEntity;
        long tick = world.getGameTime();
        if (memo.ruhtles$baseLightTick() != tick) memo.ruhtles$baseLight(original.call(level, pos), tick);
        return memo.ruhtles$baseLight();
    }
}
