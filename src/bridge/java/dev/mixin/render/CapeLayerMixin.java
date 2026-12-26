package dev.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.visuals.self.Cape;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import dev.features.characters.CharacterPack;
import dev.features.characters.CharacterRender;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CapeLayer.class)
public abstract class CapeLayerMixin {
    @Shadow @Final private HumanoidModel<AvatarRenderState> model;

    @Shadow
    protected abstract boolean hasLayer(ItemStack itemStack, EquipmentClientInfo.LayerType layerType);

    @Unique
    private boolean ruhtles$moved;

    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
        at = @At("HEAD"), cancellable = true)
    private void onSubmit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot, CallbackInfo ci) {
        CharacterPack character = CharacterRender.active(state);
        if (!Cape.applies(state)) {
            ruhtles$moved = character != null;
            if (character != null) {
                poseStack.pushPose();
                CharacterRender.onBack(poseStack, character);
            }
            return;
        }
        ci.cancel();
        if (hasLayer(state.chestEquipment, EquipmentClientInfo.LayerType.WINGS)) return;
        poseStack.pushPose();
        if (character != null) CharacterRender.onBack(poseStack, character);
        if (hasLayer(state.chestEquipment, EquipmentClientInfo.LayerType.HUMANOID)) poseStack.translate(0.0F, -0.053125F, 0.06875F);
        collector.submitModel(model, state, poseStack, RenderTypes.entityTranslucent(Cape.texture()), lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }

    @Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
        at = @At("RETURN"))
    private void onSubmitReturn(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot, CallbackInfo ci) {
        if (!ruhtles$moved) return;
        ruhtles$moved = false;
        poseStack.popPose();
    }
}
