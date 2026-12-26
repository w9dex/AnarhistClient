package dev.mixin.optimization.hud;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.optimization.HudCache;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
public abstract class HudDrawMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void ruhtles$cachedHud(GuiRenderer renderer, Operation<Void> original) {
        if (!HudCache.active()) {
            original.call(renderer);
            return;
        }
        if (!HudCache.reuse()) HudCache.draw(() -> original.call(renderer));
        if (!minecraft.gui.hud.isHidden()) {
            GuiGraphicsExtractor graphics = new GuiGraphicsExtractor(minecraft, ((GameRenderer) (Object) this).gameRenderState().guiRenderState, 0, 0);
            HudPartsInvoker hud = (HudPartsInvoker) minecraft.gui.hud;
            DeltaTracker deltaTracker = minecraft.getDeltaTracker();
            hud.ruhtles$cameraOverlays(graphics, deltaTracker);
            hud.ruhtles$crosshair(graphics, deltaTracker);
            original.call(renderer);
        }
        HudCache.composite();
    }
}
