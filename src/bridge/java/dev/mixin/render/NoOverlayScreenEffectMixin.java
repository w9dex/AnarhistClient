package dev.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.visuals.screen.NoOverlay;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public abstract class NoOverlayScreenEffectMixin {
    @Unique
    private static boolean ruhtles$fireLowered;

    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
    private static void ruhtles$onFire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        float offset = NoOverlay.fireOffset();
        if (offset < 0) {
            ci.cancel();
            return;
        }
        if (offset > 0) {
            poseStack.pushPose();
            poseStack.translate(0, -offset, 0);
            ruhtles$fireLowered = true;
        }
    }

    @Inject(method = "submitFire", at = @At("TAIL"))
    private static void ruhtles$afterFire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
        if (ruhtles$fireLowered) {
            poseStack.popPose();
            ruhtles$fireLowered = false;
        }
    }

    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void ruhtles$onWater(CallbackInfo ci) {
        if (NoOverlay.hides(NoOverlay.Overlay.WATER)) ci.cancel();
    }

    @Inject(method = "submitBlockSprite", at = @At("HEAD"), cancellable = true)
    private static void ruhtles$onInWall(CallbackInfo ci) {
        if (NoOverlay.hides(NoOverlay.Overlay.IN_WALL)) ci.cancel();
    }

    @Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
    private void ruhtles$onTotem(CallbackInfo ci) {
        if (NoOverlay.hides(NoOverlay.Overlay.TOTEM)) ci.cancel();
    }
}
