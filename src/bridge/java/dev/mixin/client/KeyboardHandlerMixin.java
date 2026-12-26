package dev.mixin.client;

import dev.boot.Ruhtles;
import dev.core.event.game.CharTypedEvent;
import dev.core.event.game.KeyAction;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void onKeyPress(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (handle != minecraft.getWindow().handle()) return;

        if (Ruhtles.EVENT_BUS.post(dev.core.event.game.KeyEvent.get(event.key(), event.modifiers(), KeyAction.get(action))).isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void onCharTyped(long handle, CharacterEvent event, CallbackInfo ci) {
        if (handle != minecraft.getWindow().handle()) return;

        if (Ruhtles.EVENT_BUS.post(CharTypedEvent.get(event.codepoint())).isCancelled()) ci.cancel();
    }
}
