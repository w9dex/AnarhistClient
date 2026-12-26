package dev.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.visuals.self.HandShader;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarHandMixin {
    @Inject(method = "renderHand", at = @At("TAIL"))
    private void onRenderHand(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, Identifier skinTexture, ModelPart arm, boolean hasSleeve, CallbackInfo ci) {
        if (!HandShader.active() || dev.features.characters.Characters.worn() != null) return;
        collector.submitModelPart(arm, poseStack, HandShader.renderType(skinTexture), lightCoords, HandShader.packedParams(), null, HandShader.color());
    }
}
