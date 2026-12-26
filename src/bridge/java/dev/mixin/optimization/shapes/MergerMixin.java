package dev.mixin.optimization.shapes;

import dev.optimization.ArrayMerger;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.phys.shapes.IndexMerger;
import net.minecraft.world.phys.shapes.Shapes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Shapes.class)
public abstract class MergerMixin {
    @Inject(method = "createIndexMerger", at = @At(value = "NEW", target = "net/minecraft/world/phys/shapes/IndirectMerger"), cancellable = true)
    private static void ruhtles$arrayMerger(int cost, DoubleList first, DoubleList second, boolean firstOnlyMatters, boolean secondOnlyMatters,
                                            CallbackInfoReturnable<IndexMerger> cir) {
        cir.setReturnValue(new ArrayMerger(first, second, firstOnlyMatters, secondOnlyMatters));
    }
}
