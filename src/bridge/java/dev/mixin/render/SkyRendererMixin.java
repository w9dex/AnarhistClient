package dev.mixin.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.features.visuals.world.SkyShader;
import dev.gfx.world.SeasonSky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void ruhtles$drawSky(GpuBufferSlice fog, SkyRenderState state, CallbackInfo ci) {
        var target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (SeasonSky.render(target) || SkyShader.drawBackdrop(target)) ci.cancel();
    }
}
