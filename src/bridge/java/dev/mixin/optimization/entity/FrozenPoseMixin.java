package dev.mixin.optimization.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.optimization.FrozenPoses;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ModelFeatureRenderer.class)
public abstract class FrozenPoseMixin {
    @Unique
    private @Nullable Object ruhtles$capture;

    @WrapOperation(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V"))
    private void ruhtles$skipPose(Model<?> model, Object state, Operation<Void> original, ModelFeatureRenderer.Submit<?> submit) {
        ruhtles$capture = FrozenPoses.capture(submit, submit.pose().pose());
        if (ruhtles$capture == null || !FrozenPoses.fresh(ruhtles$capture)) original.call(model, state);
    }

    @WrapOperation(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void ruhtles$replay(Model<?> model, PoseStack poseStack, VertexConsumer buffer, int light, int overlay, int color, Operation<Void> original) {
        Object capture = ruhtles$capture;
        ruhtles$capture = null;
        if (capture == null) {
            original.call(model, poseStack, buffer, light, overlay, color);
            return;
        }
        Matrix4f pose = poseStack.last().pose();
        if (!FrozenPoses.fresh(capture)) original.call(model, poseStack, FrozenPoses.record(capture, pose), light, overlay, color);
        FrozenPoses.replay(capture, pose, buffer);
    }
}
