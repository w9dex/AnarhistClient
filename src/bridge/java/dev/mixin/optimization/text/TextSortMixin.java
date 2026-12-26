package dev.mixin.optimization.text;

import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = RenderTypes.class, priority = 500)
public abstract class TextSortMixin {
    @Redirect(method = { "lambda$static$30", "lambda$static$31", "lambda$static$33" }, require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/rendertype/RenderSetup$RenderSetupBuilder;sortOnUpload()Lnet/minecraft/client/renderer/rendertype/RenderSetup$RenderSetupBuilder;"))
    private static RenderSetup.RenderSetupBuilder ruhtles$unsortedText(RenderSetup.RenderSetupBuilder builder) {
        return builder;
    }
}
