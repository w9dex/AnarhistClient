package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.BlockEntityMemo;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityChecksMixin {
    @WrapOperation(method = "tryExtractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BlockEntityType;isValid(Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean ruhtles$validOnce(BlockEntityType<?> type, BlockState state, Operation<Boolean> original, BlockEntity blockEntity, float partialTicks,
                                      ModelFeatureRenderer.CrumblingOverlay breakProgress, boolean globallyRendered) {
        if (!Optimization.running()) return original.call(type, state);
        BlockEntityMemo memo = (BlockEntityMemo) blockEntity;
        if (memo.ruhtles$checkedState() != state) memo.ruhtles$valid(state, original.call(type, state));
        return memo.ruhtles$valid();
    }

    @WrapOperation(method = "tryExtractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRender(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean ruhtles$rangeOncePerTick(BlockEntityRenderer<BlockEntity, ?> renderer, BlockEntity blockEntity, Vec3 camera, Operation<Boolean> original) {
        if (!Optimization.running() || blockEntity.getLevel() == null) return original.call(renderer, blockEntity, camera);
        BlockEntityMemo memo = (BlockEntityMemo) blockEntity;
        long tick = blockEntity.getLevel().getGameTime();
        if (memo.ruhtles$rangeTick() != tick) memo.ruhtles$inRange(original.call(renderer, blockEntity, camera), tick);
        return memo.ruhtles$inRange();
    }
}
