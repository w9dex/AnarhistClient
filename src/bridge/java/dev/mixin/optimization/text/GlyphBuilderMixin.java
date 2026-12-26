package dev.mixin.optimization.text;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.mixin.optimization.entity.VertexBuilderInvoker;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.renderer.feature.TextFeatureRenderer$GlyphRenderer")
public abstract class GlyphBuilderMixin {
    @Unique
    private RenderType ruhtles$lastType;
    @Unique
    private VertexConsumer ruhtles$lastBuilder;

    @Redirect(method = "acceptRenderable", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/feature/TextFeatureRenderer;getVertexBuilder(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lcom/mojang/blaze3d/vertex/VertexConsumer;"))
    private VertexConsumer ruhtles$sameBuilder(TextFeatureRenderer renderer, RenderType type) {
        if (type != ruhtles$lastType) {
            ruhtles$lastType = type;
            ruhtles$lastBuilder = ((VertexBuilderInvoker) (Object) renderer).ruhtles$builder(type);
        }
        return ruhtles$lastBuilder;
    }
}
