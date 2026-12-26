package dev.mixin.bots;

import baritone.api.IBaritone;
import dev.features.bots.BotBaritone;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Baritone (bundled, class name kept) ticks and dispatches to every instance from getAllBaritones() against
 * Minecraft.player. Bot instances must only ever see their own bot, so the list is filtered by the current session.
 */
@Pseudo
@Mixin(targets = "baritone.BaritoneProvider", remap = false)
public abstract class BotBaritoneProviderMixin {
    @Inject(method = "getAllBaritones", at = @At("RETURN"), cancellable = true, remap = false)
    private void ruhtles$botBaritones(CallbackInfoReturnable<List<IBaritone>> cir) {
        cir.setReturnValue(BotBaritone.filter(cir.getReturnValue()));
    }
}
