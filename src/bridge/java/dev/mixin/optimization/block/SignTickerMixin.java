package dev.mixin.optimization.block;

import dev.features.misc.Optimization;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ SignBlock.class, CeilingHangingSignBlock.class, WallHangingSignBlock.class })
public abstract class SignTickerMixin {
    @Inject(method = "getTicker", at = @At("HEAD"), cancellable = true)
    private void ruhtles$noClientTicker(Level level, BlockState state, BlockEntityType<?> type, CallbackInfoReturnable<BlockEntityTicker<?>> cir) {
        if (level.isClientSide() && Optimization.running()) cir.setReturnValue(null);
    }
}
