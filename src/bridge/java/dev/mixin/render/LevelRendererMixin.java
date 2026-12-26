package dev.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.boot.Ruhtles;
import dev.core.event.render.WorldRenderEvent;
import dev.features.misc.Optimization;
import dev.features.visuals.world.DynamicLights;
import dev.features.visuals.screen.NoOverlay.Overlay;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Unique
    private final World3D ruhtles$world = new World3D();

    @ModifyExpressionValue(method = "addSkyPass", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/renderer/state/level/CameraEntityRenderState;doesMobEffectBlockSky:Z"))
    private boolean ruhtles$skyBlockedByEffects(boolean blocked) {
        return blocked && !Optimization.skipsCavaOverlay(Overlay.BLINDNESS);
    }

    @Inject(method = "submitBlockOutline", at = @At("HEAD"), cancellable = true)
    private void onSubmitBlockOutline(com.mojang.blaze3d.vertex.PoseStack poseStack, SubmitNodeCollector collector, LevelRenderState levelRenderState, CallbackInfo ci) {
        if (Ruhtles.MODULES.get(dev.features.visuals.esp.BlockHighlight.class).isEnabled()) ci.cancel();
    }

    @Inject(method = "submitFeatures", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;finalizeGizmoCollection()V"))
    private void onSubmitFeatures(LevelRenderState levelRenderState, SubmitNodeCollector collector, boolean renderOutline, CallbackInfo ci) {
        float partialTicks = levelRenderState.cameraRenderState.cameraEntityPartialTicks;
        if (Ruhtles.EVENT_BUS.isListening(WorldRenderEvent.class)) {
            ruhtles$world.begin(collector, levelRenderState.cameraRenderState.pos);
            Ruhtles.EVENT_BUS.post(WorldRenderEvent.get(ruhtles$world, partialTicks));
        }
        DynamicLights.finishFrame(partialTicks);
        if (dev.features.visuals.world.SeasonGrade.activeEffect() != null) {
            dev.gfx.world.WorldFx.upload(partialTicks);
            dev.gfx.world.SeasonWater.submit(ruhtles$world);
        }
    }
}
