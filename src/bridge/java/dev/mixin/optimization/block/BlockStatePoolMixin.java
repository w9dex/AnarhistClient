package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.StateMemo;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.PistonHeadRenderer;
import net.minecraft.client.renderer.blockentity.SpawnerRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.blockentity.state.SpawnerRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockStatePoolMixin {
    @WrapOperation(method = "tryExtractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;createRenderState()Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"))
    private BlockEntityRenderState ruhtles$reuse(BlockEntityRenderer<?, ?> renderer, Operation<BlockEntityRenderState> original, BlockEntity blockEntity,
                                                 float partialTicks, ModelFeatureRenderer.CrumblingOverlay breakProgress, boolean globallyRendered) {
        if (!Optimization.running() || !poolable(renderer)) return original.call(renderer);
        StateMemo memo = (StateMemo) blockEntity;
        if (memo.ruhtles$state(renderer) instanceof BlockEntityRenderState reused) {
            if (reused instanceof SpawnerRenderState spawner) spawner.displayEntity = null;
            return reused;
        }
        BlockEntityRenderState fresh = original.call(renderer);
        memo.ruhtles$state(fresh, renderer);
        return fresh;
    }

    private static boolean poolable(BlockEntityRenderer<?, ?> renderer) {
        Class<?> type = renderer.getClass();
        return type == ChestRenderer.class || type == SpawnerRenderer.class || type == PistonHeadRenderer.class;
    }
}
