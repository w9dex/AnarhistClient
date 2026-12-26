package dev.mixin.character;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.characters.CharacterPack;
import dev.features.characters.CharacterRender;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CustomHeadLayer.class)
public abstract class CharacterHeadItemMixin {
    @WrapOperation(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;FF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/HeadedModel;translateToHead(Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void onTranslateToHead(HeadedModel model, PoseStack poseStack, Operation<Void> original,
                                   PoseStack outerPose, SubmitNodeCollector collector, int light, LivingEntityRenderState state, float yRot, float xRot) {
        CharacterPack pack = CharacterRender.active(state);
        if (pack == null || !(model instanceof HumanoidModel<?> humanoid)) {
            original.call(model, poseStack);
            return;
        }
        CharacterRender.beforePart(poseStack, pack, humanoid, CharacterPack.HEAD);
        original.call(model, poseStack);
        CharacterRender.fit(poseStack, pack, "head");
    }
}
