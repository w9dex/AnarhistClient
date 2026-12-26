package dev.mixin.bots;

import dev.features.bots.BotContext;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Background bots are silent: any sound started while a background bot's context is active (its packets, its world
 * and player ticking) is dropped. The controlled account plays sounds normally, outside any bot context.
 */
@Mixin(SoundManager.class)
public abstract class BotSoundMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botPlay(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (BotContext.muted()) cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
    }

    @Inject(method = "playDelayed", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botPlayDelayed(SoundInstance sound, int delay, CallbackInfo ci) {
        if (BotContext.muted()) ci.cancel();
    }

    @Inject(method = "queueTickingSound", at = @At("HEAD"), cancellable = true)
    private void ruhtles$botTicking(TickableSoundInstance sound, CallbackInfo ci) {
        if (BotContext.muted()) ci.cancel();
    }
}
