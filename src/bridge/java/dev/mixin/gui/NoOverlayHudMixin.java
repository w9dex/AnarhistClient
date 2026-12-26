package dev.mixin.gui;

import dev.features.misc.Optimization;
import dev.features.visuals.screen.NoOverlay;
import dev.features.visuals.screen.NoOverlay.Overlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class NoOverlayHudMixin {
    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
    private void ruhtles$vignette(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.VIGNETTE)) ci.cancel();
    }

    @Inject(method = "extractSpyglassOverlay", at = @At("HEAD"), cancellable = true)
    private void ruhtles$spyglass(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.SPYGLASS)) ci.cancel();
    }

    @Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void ruhtles$textureOverlay(GuiGraphicsExtractor graphics, Identifier texture, float alpha, CallbackInfo ci) {
        boolean snow = texture.getPath().contains("powder_snow");
        if (NoOverlay.hides(snow ? Overlay.POWDER_SNOW : Overlay.PUMPKIN)) ci.cancel();
    }

    @Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
    private void ruhtles$portal(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.PORTAL)) ci.cancel();
    }

    @Inject(method = "extractConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void ruhtles$nausea(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.NAUSEA)) ci.cancel();
    }

    @Inject(method = "extractBossOverlay", at = @At("HEAD"), cancellable = true)
    private void ruhtles$bossBar(CallbackInfo ci) {
        if (Optimization.skipsBossBars() || NoOverlay.hides(Overlay.BOSS_BAR)) ci.cancel();
    }

    @Inject(method = "extractScoreboardSidebar", at = @At("HEAD"), cancellable = true)
    private void ruhtles$scoreboard(CallbackInfo ci) {
        if (Optimization.skipsScoreboard() || NoOverlay.hides(Overlay.SCOREBOARD)) ci.cancel();
    }

    @Inject(method = "extractTitle", at = @At("HEAD"), cancellable = true)
    private void ruhtles$titles(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.TITLES)) ci.cancel();
    }

    @Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void ruhtles$actionBar(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.ACTION_BAR)) ci.cancel();
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void ruhtles$effects(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.EFFECTS)) ci.cancel();
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void ruhtles$itemName(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.ITEM_NAME)) ci.cancel();
    }

    @Inject(method = "extractSleepOverlay", at = @At("HEAD"), cancellable = true)
    private void ruhtles$sleep(CallbackInfo ci) {
        if (NoOverlay.hides(Overlay.SLEEP)) ci.cancel();
    }
}
