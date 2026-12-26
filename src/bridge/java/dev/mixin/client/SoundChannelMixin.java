package dev.mixin.client;

import com.mojang.blaze3d.audio.Channel;
import dev.features.visuals.world.RTXSounds;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
public abstract class SoundChannelMixin {
    @Shadow @Final private int source;

    @Inject(method = "play", at = @At("HEAD"))
    private void onPlay(CallbackInfo ci) {
        RTXSounds.onPlay(source);
    }
}
