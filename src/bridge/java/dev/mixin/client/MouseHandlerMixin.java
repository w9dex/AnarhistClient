package dev.mixin.client;

import dev.boot.Ruhtles;
import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.MouseScrollEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void onTurnPlayerRadial(double mousea, CallbackInfo ci) {
        if (dev.ui.clickgui.RadialMenu.capture(accumulatedDX, accumulatedDY)) {
            accumulatedDX = 0;
            accumulatedDY = 0;
            ci.cancel();
        }
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void onTurnPlayer(double mousea, CallbackInfo ci) {
        dev.features.combat.AimAssist.frame(accumulatedDX != 0 || accumulatedDY != 0);
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void onButton(long handle, MouseButtonInfo buttonInfo, int action, CallbackInfo ci) {
        if (handle != minecraft.getWindow().handle()) return;

        if (Ruhtles.EVENT_BUS.post(MouseButtonEvent.get(buttonInfo.button(), buttonInfo.modifiers(), KeyAction.get(action))).isCancelled()) {
            ci.cancel();
        }
    }

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 0)
    private double onTurnX(double x) {
        return dev.features.combat.AimAssist.turnX(x / dev.features.visuals.camera.Zoom.factor());
    }

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"), index = 1)
    private double onTurnY(double y) {
        return dev.features.combat.AimAssist.turnY(y / dev.features.visuals.camera.Zoom.factor());
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void onScroll(long handle, double horizontal, double vertical, CallbackInfo ci) {
        if (handle != minecraft.getWindow().handle()) return;

        if (Ruhtles.EVENT_BUS.post(MouseScrollEvent.get(horizontal, vertical)).isCancelled()) ci.cancel();
    }
}
