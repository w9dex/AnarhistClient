package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import com.mojang.math.Axis;
import dev.optimization.BlockEntityMemo;
import dev.optimization.Turns;
import org.joml.Quaternionf;
import it.unimi.dsi.fastutil.ints.Int2IntFunction;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChestRenderer.class)
public abstract class ChestPairMixin {
    private static final String EXTRACT = "extractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/renderer/blockentity/state/ChestRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V";

    @WrapOperation(method = EXTRACT, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/block/ChestBlock;combine(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Z)Lnet/minecraft/world/level/block/DoubleBlockCombiner$NeighborCombineResult;"))
    private DoubleBlockCombiner.NeighborCombineResult<?> ruhtles$pairOncePerTick(ChestBlock block, BlockState state, Level level, BlockPos pos, boolean ignoreBlocked,
                                                                                Operation<DoubleBlockCombiner.NeighborCombineResult<?>> original, BlockEntity blockEntity,
                                                                                ChestRenderState renderState, float partialTicks, Vec3 camera,
                                                                                ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        if (!Optimization.running()) return original.call(block, state, level, pos, ignoreBlocked);
        BlockEntityMemo memo = (BlockEntityMemo) blockEntity;
        long tick = level.getGameTime();
        if (memo.ruhtles$pair(tick) instanceof DoubleBlockCombiner.NeighborCombineResult<?> pair) return pair;
        DoubleBlockCombiner.NeighborCombineResult<?> pair = original.call(block, state, level, pos, ignoreBlocked);
        memo.ruhtles$pair(pair, tick);
        return pair;
    }

    @WrapOperation(method = EXTRACT, at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/ints/Int2IntFunction;applyAsInt(I)I"))
    private int ruhtles$pairLightOncePerTick(Int2IntFunction combiner, int light, Operation<Integer> original, BlockEntity blockEntity,
                                             ChestRenderState renderState, float partialTicks, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        Level level = blockEntity.getLevel();
        if (!Optimization.running() || level == null) return original.call(combiner, light);
        BlockEntityMemo memo = (BlockEntityMemo) blockEntity;
        long tick = level.getGameTime();
        if (memo.ruhtles$lightTick() != tick) memo.ruhtles$light(original.call(combiner, light), tick);
        return memo.ruhtles$light();
    }

    private static final Float SHUT = 0.0F;

    @WrapOperation(method = "submit", require = 0, at = @At(value = "INVOKE", target = "Ljava/lang/Float;valueOf(F)Ljava/lang/Float;"))
    private Float ruhtles$shutLid(float openness, Operation<Float> original) {
        return openness == 0.0F && Optimization.running() ? SHUT : original.call(openness);
    }

    @WrapOperation(method = "submit", require = 0, at = @At(value = "INVOKE", target = "Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;"))
    private Quaternionf ruhtles$sharedTurn(Axis axis, float degrees, Operation<Quaternionf> original) {
        Quaternionf turn = Turns.degrees(axis, degrees);
        return turn != null ? turn : original.call(axis, degrees);
    }
}
