package dev.mixin.optimization.entity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.features.misc.Optimization;
import dev.optimization.ArrayCursor;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Collection;
import java.util.Iterator;
import java.util.Map;

@Mixin(ModelPart.class)
public abstract class PartIteratorMixin {
    @Shadow
    @Final
    private Map<String, ModelPart> children;

    @Unique
    private ArrayCursor<ModelPart> ruhtles$cursor;

    @WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
        at = @At(value = "INVOKE", target = "Ljava/util/Collection;iterator()Ljava/util/Iterator;"))
    private Iterator<ModelPart> ruhtles$noIterator(Collection<ModelPart> parts, Operation<Iterator<ModelPart>> original) {
        if (!Optimization.running() || !RenderSystem.isOnRenderThread()) return original.call(parts);
        ArrayCursor<ModelPart> cursor = ruhtles$cursor;
        if (cursor == null || cursor.size() != children.size()) ruhtles$cursor = cursor = new ArrayCursor<>(parts.toArray(new ModelPart[0]));
        return cursor.rewind();
    }
}
