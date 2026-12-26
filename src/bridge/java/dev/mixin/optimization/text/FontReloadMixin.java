package dev.mixin.optimization.text;

import dev.optimization.StableText;
import net.minecraft.client.gui.font.FontManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FontManager.class)
public abstract class FontReloadMixin {
    @Inject(method = { "apply", "updateOptions" }, at = @At("TAIL"))
    private void ruhtles$forgetGlyphs(CallbackInfo ci) {
        StableText.fontsChanged();
    }
}
