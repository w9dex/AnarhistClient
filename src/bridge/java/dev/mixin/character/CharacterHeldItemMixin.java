package dev.mixin.character;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.characters.CharacterPack;
import dev.features.characters.CharacterRender;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandLayer.class)
public abstract class CharacterHeldItemMixin {
    @WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void onTranslateToHand(ArmedModel<?> model, EntityRenderState state, HumanoidArm arm, PoseStack poseStack, Operation<Void> original) {
        CharacterPack pack = CharacterRender.active(state);
        if (pack == null || !(model instanceof HumanoidModel<?> humanoid)) {
            original.call(model, state, arm, poseStack);
            return;
        }
        int part = arm == HumanoidArm.RIGHT ? CharacterPack.RIGHT_ARM : CharacterPack.LEFT_ARM;
        CharacterRender.beforePart(poseStack, pack, humanoid, part);
        original.call(model, state, arm, poseStack);
        CharacterRender.fitHand(poseStack, pack, arm == HumanoidArm.RIGHT);
    }
}
