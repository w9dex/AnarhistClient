package dev.mixin.gui;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.gfx.world.PlayerPreview;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PictureInPictureRenderer.class)
public abstract class PictureInPictureRendererMixin {
    @Shadow
    private GpuTextureView textureView;

    @Inject(method = "blitTexture", at = @At("HEAD"), cancellable = true)
    private void onBlit(PictureInPictureRenderState state, GuiRenderState guiState, CallbackInfo ci) {
        if (state instanceof GuiEntityRenderState entity && textureView != null && (PlayerPreview.capture(entity.renderState(), textureView) || dev.gfx.world.WeaponPreview.capture(entity.renderState(), textureView))) ci.cancel();
    }
}
