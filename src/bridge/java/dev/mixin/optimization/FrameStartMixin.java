package dev.mixin.optimization;

import dev.optimization.FrozenPoses;
import dev.optimization.PosePool;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class FrameStartMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void ruhtles$newFrame(boolean advanceGameTime, CallbackInfo ci) {
        PosePool.newFrame();
        FrozenPoses.newFrame();
    }
}
