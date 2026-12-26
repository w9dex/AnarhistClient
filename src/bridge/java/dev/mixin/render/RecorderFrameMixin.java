package dev.mixin.render;

import dev.features.recorder.Recorder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class RecorderFrameMixin {
    @Shadow @Final public GameRenderer gameRenderer;

    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V"))
    private void ruhtles$recordFrame(boolean advanceGameTime, CallbackInfo ci) {
        Recorder.onFrame(gameRenderer.mainRenderTarget());
    }
}
