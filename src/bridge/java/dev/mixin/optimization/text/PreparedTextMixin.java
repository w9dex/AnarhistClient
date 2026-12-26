package dev.mixin.optimization.text;

import dev.features.misc.Optimization;
import dev.optimization.StableText;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Font.class)
public abstract class PreparedTextMixin {
    private static final String PREPARE = "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;";

    @Inject(method = PREPARE, at = @At("HEAD"), cancellable = true)
    private void ruhtles$known(FormattedCharSequence text, float x, float y, int color, boolean shadow, boolean includeEmpty, int background,
                               CallbackInfoReturnable<Font.PreparedText> cir) {
        if (!(text instanceof StableText stable) || !Optimization.running()) return;
        Font.PreparedText known = stable.prepared(x, y, color, shadow, includeEmpty, background);
        if (known != null) cir.setReturnValue(known);
    }

    @Inject(method = PREPARE, at = @At("RETURN"))
    private void ruhtles$learn(FormattedCharSequence text, float x, float y, int color, boolean shadow, boolean includeEmpty, int background,
                               CallbackInfoReturnable<Font.PreparedText> cir) {
        if (text instanceof StableText stable && Optimization.running()) stable.prepared(x, y, color, shadow, includeEmpty, background, cir.getReturnValue());
    }
}
