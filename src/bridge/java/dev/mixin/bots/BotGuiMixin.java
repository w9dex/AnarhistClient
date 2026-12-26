package dev.mixin.bots;

import dev.features.bots.BotContext;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A screen opened by a background session (loading screen, container, death screen) stays with that session. */
@Mixin(value = Gui.class, priority = 500)
public abstract class BotGuiMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void ruhtles$backgroundScreen(Screen screen, CallbackInfo ci) {
        if (!BotContext.swapped()) return;
        BotContext.setBackgroundScreen(screen);
        ci.cancel();
    }
}
