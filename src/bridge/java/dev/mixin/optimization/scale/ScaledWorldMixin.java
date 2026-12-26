package dev.mixin.optimization.scale;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.optimization.RenderScale;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class ScaledWorldMixin {
    @Shadow
    @Final
    @Mutable
    private RenderTarget mainRenderTarget;
    @Shadow
    @Final
    private RenderTarget hud3DTarget;
    @Shadow
    @Final
    private GameRenderState gameRenderState;
    @Shadow
    @Final
    private GlobalSettingsUniform globalSettingsUniform;

    @Unique
    private int ruhtles$width;
    @Unique
    private int ruhtles$height;
    @Unique
    private double ruhtles$glint;
    @Unique
    private long ruhtles$gameTime;
    @Unique
    private float ruhtles$partialTicks;
    @Unique
    private int ruhtles$blur;
    @Unique
    private Vec3 ruhtles$camera;
    @Unique
    private boolean ruhtles$rgss;

    @Inject(method = "render", at = @At("HEAD"))
    private void ruhtles$frame(CallbackInfo ci) {
        RenderScale.frame();
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlobalSettingsUniform;update(IIDJFILnet/minecraft/world/phys/Vec3;Z)V"))
    private void ruhtles$scaledSettings(GlobalSettingsUniform uniform, int width, int height, double glint, long gameTime, float partialTicks, int blur, Vec3 camera,
                                        boolean rgss, Operation<Void> original) {
        original.call(uniform, width, height, glint, gameTime, partialTicks, blur, camera, rgss);
        if (!RenderScale.active() || !gameRenderState.shouldRenderLevel) return;
        ruhtles$width = width;
        ruhtles$height = height;
        ruhtles$glint = glint;
        ruhtles$gameTime = gameTime;
        ruhtles$partialTicks = partialTicks;
        ruhtles$blur = blur;
        ruhtles$camera = camera;
        ruhtles$rgss = rgss;
        RenderScale.settings().update(RenderScale.scaled(width), RenderScale.scaled(height), glint, gameTime, partialTicks, blur, camera, rgss);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
    private void ruhtles$scaleDown(CallbackInfo ci) {
        if (RenderScale.active()) mainRenderTarget = RenderScale.begin(mainRenderTarget);
        if (hud3DTarget.width != mainRenderTarget.width || hud3DTarget.height != mainRenderTarget.height) {
            hud3DTarget.resize(mainRenderTarget.width, mainRenderTarget.height);
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;applyPostEffects()V", shift = At.Shift.AFTER))
    private void ruhtles$scaleUp(CallbackInfo ci) {
        if (!RenderScale.swapped()) return;
        mainRenderTarget = RenderScale.end();
        globalSettingsUniform.update(ruhtles$width, ruhtles$height, ruhtles$glint, ruhtles$gameTime, ruhtles$partialTicks, ruhtles$blur, ruhtles$camera, ruhtles$rgss);
    }
}
