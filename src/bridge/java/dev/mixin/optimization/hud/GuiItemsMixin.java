package dev.mixin.optimization.hud;

import dev.optimization.GuiItems;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public abstract class GuiItemsMixin {
    @Inject(method = "prepareItemElements", at = @At("HEAD"))
    private void ruhtles$decide(CallbackInfo ci) {
        GuiItems.decide();
    }
}
