package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import dev.optimization.TickMemo;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.PistonHeadRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PistonHeadRenderer.class)
public abstract class PistonBiomeMixin {
    private static final long FOREVER = 0;

    @WrapOperation(method = "extractRenderState(Lnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;Lnet/minecraft/client/renderer/blockentity/state/PistonHeadRenderState;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
    @SuppressWarnings("unchecked")
    private Holder<Biome> ruhtles$biomeOnce(ClientLevel level, BlockPos pos, Operation<Holder<Biome>> original, PistonMovingBlockEntity piston) {
        if (!Optimization.running()) return original.call(level, pos);
        TickMemo memo = (TickMemo) piston;
        if (memo.ruhtles$remembered(FOREVER) instanceof Holder<?> biome) return (Holder<Biome>) biome;
        Holder<Biome> biome = original.call(level, pos);
        memo.ruhtles$remember(biome, FOREVER);
        return biome;
    }
}
