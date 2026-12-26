package dev.mixin.client;

import com.mojang.blaze3d.audio.Library;
import dev.features.recorder.GameAudio;
import java.nio.IntBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Library.class)
public abstract class SoundLibraryMixin {
    @Shadow
    private static long openDeviceOrFallback(String preferred, String systemDefault) {
        throw new AssertionError();
    }

    @Redirect(method = "init", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/audio/Library;openDeviceOrFallback(Ljava/lang/String;Ljava/lang/String;)J"))
    private long ruhtles$openDevice(String preferred, String systemDefault) {
        return GameAudio.swapDevice(openDeviceOrFallback(preferred, systemDefault));
    }

    @Redirect(method = "init", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/openal/ALC10;alcCreateContext(JLjava/nio/IntBuffer;)J"))
    private long ruhtles$createContext(long device, IntBuffer attr) {
        return GameAudio.createContext(device, attr);
    }

    @ModifyArg(method = "init", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/audio/Library;queryDeviceName(J)Ljava/lang/String;"))
    private long ruhtles$nameDevice(long device) {
        return GameAudio.nameDevice(device);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void ruhtles$afterInit(CallbackInfo ci) {
        GameAudio.afterInit();
    }

    @Inject(method = "cleanup", at = @At("HEAD"))
    private void ruhtles$beforeCleanup(CallbackInfo ci) {
        GameAudio.beforeCleanup();
    }

    @Inject(method = "isCurrentDeviceDisconnected", at = @At("HEAD"), cancellable = true)
    private void ruhtles$disconnected(CallbackInfoReturnable<Boolean> cir) {
        if (GameAudio.isLoopback()) cir.setReturnValue(GameAudio.outputLost());
    }
}
