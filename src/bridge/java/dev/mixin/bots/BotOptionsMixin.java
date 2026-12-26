package dev.mixin.bots;

import dev.features.bots.BotContext;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A bot's login / chunk-radius packets set the server render distance, which made your renderer rebuild (the world
 * blinked when a bot joined). Britva skipped it for background sessions too.
 */
@Mixin(Options.class)
public abstract class BotOptionsMixin {
    @Inject(method = "setServerRenderDistance", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botRenderDistance(int distance, CallbackInfo ci) {
        if (BotContext.swapped()) ci.cancel();
    }
}
