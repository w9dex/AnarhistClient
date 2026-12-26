package dev.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.visuals.self.SwingAnimation;
import dev.features.visuals.self.ViewModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsAndItemsRendererMixin {
    @Inject(method = "swingArm", at = @At("HEAD"), cancellable = true)
    private void onSwingArm(float animation, PoseStack poseStack, int invert, HumanoidArm arm, CallbackInfo ci) {
        if (SwingAnimation.apply(animation, poseStack, invert)) ci.cancel();
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V",
        shift = At.Shift.AFTER, ordinal = 4))
    private void onRestPose(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float frameInterp, float xRot, InteractionHand hand,
                            float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        if (attack > 0) return;
        Minecraft mc = Minecraft.getInstance();
        HumanoidArm main = mc.player != null ? mc.player.getMainArm() : HumanoidArm.RIGHT;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? main : main.getOpposite();
        SwingAnimation.apply(0, poseStack, arm == HumanoidArm.RIGHT ? 1 : -1);
    }

    @Inject(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER, ordinal = 0))
    private void onSubmitArmWithItem(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float frameInterp, float xRot, InteractionHand hand,
                                     float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        HumanoidArm main = mc.player != null ? mc.player.getMainArm() : HumanoidArm.RIGHT;
        ViewModel.apply(poseStack, hand == InteractionHand.MAIN_HAND ? main : main.getOpposite());
        if (hand == InteractionHand.MAIN_HAND) {
            dev.features.misc.CherryDebug.applyGunPose(poseStack, main, frameInterp);
            if (dev.features.misc.CherryDebug.gunHeld()) dev.features.pizza.visuals.WeaponView.applyTestGun(poseStack, main);
            if (dev.features.misc.CherryDebug.gunHeld()) dev.features.pizza.visuals.SkinChanger.beginTestGun();
        }
    }

    @Inject(method = "submitArmWithItem", at = @At("RETURN"))
    private void onSubmitArmWithItemEnd(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float frameInterp, float xRot, InteractionHand hand,
                                        float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, CallbackInfo ci) {
        dev.features.pizza.visuals.WeaponView.endDraw();
        dev.features.pizza.visuals.SkinChanger.end();
    }
}
