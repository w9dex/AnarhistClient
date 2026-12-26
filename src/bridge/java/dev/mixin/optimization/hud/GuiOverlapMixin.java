package dev.mixin.optimization.hud;

import dev.optimization.SpatialList;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(GuiRenderState.class)
public abstract class GuiOverlapMixin {
    @Inject(method = "hasIntersection", at = @At("HEAD"), cancellable = true)
    private void ruhtles$grid(ScreenRectangle bounds, List<? extends ScreenArea> states, CallbackInfoReturnable<Boolean> cir) {
        if (states instanceof SpatialList<?> grid && grid.indexed()) cir.setReturnValue(grid.intersects(bounds));
    }
}
