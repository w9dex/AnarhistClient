package dev.mixin.optimization;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.features.misc.Optimization;
import dev.optimization.QuadOrder;
import it.unimi.dsi.fastutil.ints.IntComparator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(VertexSorting.class)
public interface VertexSortingMixin {
    @WrapOperation(method = "lambda$byDistance$0", at = @At(value = "INVOKE",
        target = "Lit/unimi/dsi/fastutil/ints/IntArrays;mergeSort([ILit/unimi/dsi/fastutil/ints/IntComparator;)V"))
    private static void ruhtles$sortQuads(int[] order, IntComparator comparator, Operation<Void> original, @Local float[] distances) {
        if (order.length >= 256 && Optimization.running()) QuadOrder.byDistance(order, distances);
        else original.call(order, comparator);
    }
}
