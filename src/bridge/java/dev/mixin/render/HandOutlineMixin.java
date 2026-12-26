package dev.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.gfx.world.HandOutline;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class HandOutlineMixin {
    @Shadow @Final private RenderTarget mainRenderTarget;

    @WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"))
    private FeatureRenderDispatcher.PreparedFrame onPrepareHandFrame(FeatureRenderDispatcher dispatcher, SubmitNodeStorage storage,
                                                                     Operation<FeatureRenderDispatcher.PreparedFrame> original) {
        FeatureRenderDispatcher.PreparedFrame frame = original.call(dispatcher, storage);
        HandOutline.drawMask(frame, mainRenderTarget);
        return frame;
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void onRenderItemInHandStart(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView, CallbackInfo ci) {
        dev.gfx.world.HandFx.captureBackground(mainRenderTarget);
    }

    @Inject(method = "renderItemInHand", at = @At("RETURN"))
    private void onRenderItemInHandEnd(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView depthTextureView, CallbackInfo ci) {
        dev.gfx.world.HandFx.composite(mainRenderTarget, depthTextureView);
        HandOutline.composite(mainRenderTarget);
    }
}
