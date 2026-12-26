package dev.mixin.optimization.hud;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.optimization.AnimatedItemAtlas;
import dev.optimization.GuiItems;
import net.minecraft.client.gui.render.GuiItemAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GuiItemAtlas.class)
public abstract class GuiItemAtlasMixin {
    @ModifyExpressionValue(method = "getOrUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/TrackingItemStackRenderState;isAnimated()Z"))
    private boolean ruhtles$monitorRate(boolean animated) {
        return animated && ((Object) this instanceof AnimatedItemAtlas || GuiItems.refresh());
    }
}
