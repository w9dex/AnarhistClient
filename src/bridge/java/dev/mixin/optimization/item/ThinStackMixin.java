package dev.mixin.optimization.item;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.features.misc.Optimization;
import net.minecraft.client.renderer.entity.state.ItemClusterRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemClusterRenderState.class)
public abstract class ThinStackMixin {
    @ModifyExpressionValue(method = "extractItemGroupRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/state/ItemClusterRenderState;getRenderedAmount(I)I"))
    private int ruhtles$oneCopy(int copies) {
        return Optimization.oneItemPerStack() ? 1 : copies;
    }
}
