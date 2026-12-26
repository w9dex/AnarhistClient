package dev.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.visuals.self.AntiAim;
import dev.features.visuals.esp.Chams;
import dev.gfx.world.ChamsState;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Shadow
    protected EntityModel<?> model;

    @Shadow
    public abstract Identifier getTextureLocation(LivingEntityRenderState state);

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V")
    )
    private void onSubmitBody(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        int chams = ((ChamsState) state).ruhtles$chams();
        if (chams != 0) Chams.submit(state, chams, model, getTextureLocation(state), poseStack, collector);
    }

    @Inject(method = "scale", at = @At("HEAD"))
    private void onScale(LivingEntityRenderState state, PoseStack poseStack, CallbackInfo ci) {
        float pat = ((ChamsState) state).ruhtles$pat();
        if (pat > 0.001f) poseStack.scale(1 + pat * 0.22f, 1 - pat * 0.32f, 1 + pat * 0.22f);
    }

    @org.spongepowered.asm.mixin.injection.ModifyConstant(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            constant = @org.spongepowered.asm.mixin.injection.Constant(intValue = 654311423)
    )
    private int onInvisibleTint(int tint) {
        return dev.features.visuals.esp.SeeInvisible.tint(tint);
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
            at = @At("RETURN")
    )
    private void onExtractRenderState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
        ((ChamsState) state).ruhtles$setPat(dev.features.visuals.Bunnies.squash(entity));
        if (entity != Minecraft.getInstance().player) return;

        RotationProcess rotations = RotationProcess.get();
        if (!rotations.isSilent()) {
            AntiAim.apply(state);
            return;
        }

        if (!entity.isPassenger()) state.bodyRot = rotations.getInterpolatedBodyYaw(partialTicks);
        state.yRot = Mth.wrapDegrees(rotations.getInterpolatedYaw(partialTicks) - state.bodyRot);
        state.xRot = rotations.getInterpolatedPitch(partialTicks);

        if (state.isUpsideDown) {
            state.xRot *= -1.0f;
            state.yRot *= -1.0f;
        }
        AntiAim.apply(state);
    }
}
