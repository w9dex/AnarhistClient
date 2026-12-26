package dev.mixin.optimization.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimization.Far;
import dev.optimization.FlatItems;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(ItemFeatureRenderer.class)
public abstract class FlatItemMixin {
    @WrapOperation(method = { "prepareMainSubmit", "prepareOutlineSubmit" },
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/ItemFeatureRenderer$Submit;quads()Ljava/util/List;"))
    private List<BakedQuad> ruhtles$farFronts(ItemFeatureRenderer.Submit submit, Operation<List<BakedQuad>> original) {
        List<BakedQuad> quads = original.call(submit);
        ItemDisplayContext context = submit.displayContext();
        if (context.firstPerson() || context == ItemDisplayContext.GUI) return quads;
        Matrix4f pose = submit.pose().pose();
        double distanceSq = pose.m30() * pose.m30() + pose.m31() * pose.m31() + pose.m32() * pose.m32();
        return Far.flatItem(distanceSq) ? FlatItems.fronts(quads) : quads;
    }
}
