package dev.features.characters.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import dev.features.characters.CharacterPack;
import dev.features.characters.CharacterRender;
import org.joml.Matrix4f;

public final class CosmeticLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private CosmeticLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @SuppressWarnings("unchecked")
    public static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new CosmeticLayer((RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) avatar));
            }
        });
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || state.isInvisible || state.isSpectator) return;
        boolean self = state.id == mc.player.getId();
        boolean friendVisuals = !self && dev.features.combat.FriendsModule.visualsFor(state.id);
        if (!self && !friendVisuals && CharacterRender.active(state) == null) return;

        CharacterPack character = CharacterRender.active(state);
        if (character != null) {
            int overlay = OverlayTexture.pack(OverlayTexture.u(0), OverlayTexture.v(state.hasRedOverlay));
            CharacterRender.submit(character, getParentModel(), state, poseStack, collector, lightCoords, overlay);
        }
        if (!self && !friendVisuals) return;

        CosmeticModel.Motion motion = motion(state);
        for (CosmeticModel model : Cosmetics.wornModels()) {
            poseStack.pushPose();
            boolean head = model.anchor == CosmeticModel.Anchor.HEAD;
            if (character != null) {
                CharacterRender.translateAndFit(poseStack, character, getParentModel(), head ? CharacterPack.HEAD : CharacterPack.BODY,
                    head ? "head" : model.isFront() ? "front" : "back");
            } else {
                ModelPart part = head ? getParentModel().head : getParentModel().body;
                part.translateAndRotate(poseStack);
            }
            poseStack.scale(-1, -1, 1);
            poseStack.translate(model.x, model.y, model.z);
            if (model.yaw != 0 || model.pitch != 0 || model.roll != 0) {
                poseStack.mulPose(new Matrix4f().rotationYXZ((float) Math.toRadians(model.yaw), (float) Math.toRadians(model.pitch), (float) Math.toRadians(model.roll)));
            }
            float scale = model.scale / 16;
            poseStack.scale(scale, scale, scale);
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(model.texture),
                (pose, consumer) -> model.render(new Matrix4f(pose.pose()), consumer, lightCoords, motion));
            poseStack.popPose();
        }
        submitMount(poseStack, collector, lightCoords, state, motion, character != null);
    }

    private static void submitMount(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state,
                                    CosmeticModel.Motion motion, boolean character) {
        CosmeticModel model = Cosmetics.wornMount();
        float shown = Mounts.shown(state);
        if (model == null || shown <= 0 || character) return;
        poseStack.pushPose();
        poseStack.scale(-1, -1, 1);
        poseStack.translate(model.x, model.y, model.z);
        float grow = Mounts.scale(shown);
        poseStack.scale(grow, grow, grow);
        float scale = model.scale / 16;
        poseStack.scale(scale, scale, scale);
        java.util.Map<String, float[]> wheels = Mounts.wheels(state);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(model.texture),
            (pose, consumer) -> model.render(new Matrix4f(pose.pose()), consumer, lightCoords, motion, wheels));
        poseStack.popPose();
    }

    private static CosmeticModel.Motion motion(AvatarRenderState state) {
        if (state.isFallFlying) return CosmeticModel.Motion.FLYING;
        if (state.isVisuallySwimming) return CosmeticModel.Motion.SWIMMING;
        if (state.isCrouching) return CosmeticModel.Motion.SNEAKING;
        if (state.walkAnimationSpeed > 0.15f) return CosmeticModel.Motion.MOVING;
        return CosmeticModel.Motion.IDLE;
    }
}
