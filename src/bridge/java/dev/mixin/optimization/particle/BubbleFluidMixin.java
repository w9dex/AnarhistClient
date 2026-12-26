package dev.mixin.optimization.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.misc.Optimization;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.BubbleColumnUpParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.lang.ref.WeakReference;

@Mixin(BubbleColumnUpParticle.class)
public abstract class BubbleFluidMixin {
    @Unique
    private static final Long2ObjectOpenHashMap<FluidState> ruhtles$fluids = new Long2ObjectOpenHashMap<>();
    @Unique
    private static long ruhtles$tick = Long.MIN_VALUE;
    @Unique
    private static WeakReference<ClientLevel> ruhtles$level = new WeakReference<>(null);

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState ruhtles$fluidOncePerTick(ClientLevel level, BlockPos pos, Operation<FluidState> original) {
        if (!Optimization.running()) return original.call(level, pos);
        long tick = level.getGameTime();
        if (tick != ruhtles$tick || level != ruhtles$level.get()) {
            ruhtles$fluids.clear();
            ruhtles$tick = tick;
            ruhtles$level = new WeakReference<>(level);
        }
        long key = pos.asLong();
        FluidState fluid = ruhtles$fluids.get(key);
        if (fluid == null) {
            fluid = original.call(level, pos);
            ruhtles$fluids.put(key, fluid);
        }
        return fluid;
    }
}
