package dev.mixin.optimization.hud;

import dev.optimization.SpatialList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;

@Mixin(targets = "net.minecraft.client.renderer.state.gui.GuiRenderState$Node")
public abstract class GuiLayerListMixin {
    @Redirect(method = { "addItem", "addText", "addPicturesInPictureState", "addGuiElement" }, at = @At(value = "NEW", target = "()Ljava/util/ArrayList;"))
    private ArrayList<?> ruhtles$spatial() {
        return new SpatialList<>();
    }
}
