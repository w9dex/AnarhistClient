package dev.mixin.gui;

import dev.boot.Ruhtles;
import dev.core.event.render.Render2DEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void onRender2D(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        Ruhtles.EVENT_BUS.post(Render2DEvent.get(graphics, deltaTracker.getGameTimeDeltaPartialTick(false)));
    }

    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method = "extractHotbarAndDecorations")
    private void onHotbar(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (!dev.core.hide.Hooks.active) {
            original.call(graphics, deltaTracker);
            return;
        }
        original.call(graphics, deltaTracker);
        dev.features.visuals.PvpItemHelper.hotbar(graphics);
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void onExtractCrosshair(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (dev.core.hide.Hooks.active && dev.features.visuals.screen.Crosshair.active()) ci.cancel();
    }
}
