package dev.mixin.render;

import dev.features.pizza.visuals.SkinChanger;
import dev.features.pizza.visuals.WeaponView;
import dev.features.pizza.logic.WeaponSkins;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemFeatureRenderer.class)
public abstract class ItemFeatureRendererMixin {
    @Unique
    private int ruhtles$color;
    @Unique
    private int ruhtles$skin;

    @Inject(method = "prepareMainSubmit", at = @At("HEAD"))
    private void onPrepare(ItemFeatureRenderer.Submit submit, CallbackInfo ci) {
        ruhtles$color = WeaponView.colorOf(submit.tintLayers());
        ruhtles$skin = SkinChanger.contextOf(submit.tintLayers());
    }

    @Inject(method = "prepareMainSubmit", at = @At("RETURN"))
    private void onPrepared(ItemFeatureRenderer.Submit submit, CallbackInfo ci) {
        ruhtles$color = 0;
        ruhtles$skin = 0;
    }

    @Redirect(method = "prepareMainSubmit", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/resources/model/geometry/BakedQuad$MaterialInfo;itemRenderType()Lnet/minecraft/client/renderer/rendertype/RenderType;"))
    private RenderType onRenderType(BakedQuad.MaterialInfo material) {
        Object skin = ruhtles$skin != 0 ? WeaponSkins.resolve(material.sprite(), ruhtles$skin) : null;
        if (skin instanceof Identifier texture) {
            boolean translucent = material.layer().translucent() || ruhtles$color != 0 && (ruhtles$color >>> 24) < 255;
            return translucent ? RenderTypes.itemTranslucent(texture) : RenderTypes.itemCutout(texture);
        }
        if (ruhtles$color != 0 && (ruhtles$color >>> 24) < 255) return RenderTypes.itemTranslucent(material.sprite().atlasLocation());
        return material.itemRenderType();
    }

    @ModifyArg(method = "prepareMainSubmit", index = 1, at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;putBakedQuad(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lnet/minecraft/client/resources/model/geometry/BakedQuad;Lcom/mojang/blaze3d/vertex/QuadInstance;)V"))
    private BakedQuad onQuad(BakedQuad quad) {
        if (ruhtles$skin == 0) return quad;
        Object skin = WeaponSkins.resolve(quad.materialInfo().sprite(), ruhtles$skin);
        if (skin instanceof TextureAtlasSprite sprite) return WeaponSkins.move(quad, sprite);
        return skin == null ? quad : WeaponSkins.remap(quad);
    }

    @ModifyArg(method = "prepareMainSubmit", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/QuadInstance;setColor(I)V"))
    private int onColor(int color) {
        return ruhtles$color != 0 ? ruhtles$color : color;
    }
}
