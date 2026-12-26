package dev.mixin.optimization.block;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.misc.Optimization;
import dev.optimization.LineWidths;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractSignRenderer.class)
public abstract class SignWidthMixin {
    @WrapOperation(method = "submitSignText", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/util/FormattedCharSequence;)I"))
    private int ruhtles$measuredOnce(Font font, FormattedCharSequence line, Operation<Integer> original, SignRenderState state, PoseStack poseStack,
                                     SubmitNodeCollector collector, SignText text) {
        if (!Optimization.running()) return original.call(font, line);
        LineWidths widths = (LineWidths) text;
        int width = widths.ruhtles$width(line);
        if (width >= 0) return width;
        width = original.call(font, line);
        widths.ruhtles$width(line, width);
        return width;
    }
}
