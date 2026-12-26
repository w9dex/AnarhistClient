package dev.mixin.render;

import dev.features.visuals.world.Shader;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private List<Identifier> requestedPostEffects;
    @Shadow @Final private List<Identifier> failedPostEffects;

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private org.joml.Matrix4f captureLevelProjection(org.joml.Matrix4f projection) {
        projection = dev.features.visuals.world.AspectRatio.apply(projection);
        var camera = ((net.minecraft.client.renderer.GameRenderer) (Object) this).gameRenderState().levelRenderState.cameraRenderState;
        var stableSky = dev.features.visuals.world.AspectRatio.apply(new org.joml.Matrix4f(camera.projectionMatrix));
        dev.gfx.world.Projector.setLevelProjection(projection, stableSky);
        dev.gfx.world.Projector.setLevelCamera(camera.pos, camera.viewRotationMatrix, camera.cameraEntityPartialTicks);
        dev.features.visuals.esp.Glow.ensureParams();
        return projection;
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V"))
    private void ruhtles$drawSeasonalWaterGeometry(CallbackInfo ci) {
        if (dev.features.visuals.world.SeasonGrade.activeEffect() != null) {
            var renderer = (GameRenderer) (Object) this;
            dev.gfx.world.SeasonWater.drawMask(renderer.mainRenderTarget());
        }
    }
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void onRenderHud(CallbackInfo ci) {
        Renderer2D.get().renderHud();
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;endFrame()V", shift = At.Shift.AFTER))
    private void onRenderOverlay(CallbackInfo ci) {
        Renderer2D.get().renderOverlay();
    }

    @Inject(method = "update", at = @At("TAIL"))
    private void onUpdate(DeltaTracker deltaTracker, CallbackInfo ci) {
        dev.gfx.world.WorldFx.newFrame();
        java.util.TreeMap<Integer, java.util.List<Identifier>> ordered = new java.util.TreeMap<>();
        java.util.function.BiConsumer<Integer, Identifier> add = (order, id) -> {
            if (id != null && !failedPostEffects.contains(id)) ordered.computeIfAbsent(order, k -> new java.util.ArrayList<>()).add(id);
        };
        dev.features.visuals.world.PostFxModule.collect(add);
        add.accept(5, dev.features.visuals.world.Flower.activeEffect());
        add.accept(15, dev.features.visuals.world.DynamicLights.activeEffect());
        add.accept(65, dev.gfx.world.RippleFx.activeEffect());
        add.accept(66, dev.features.visuals.world.GlassVapor.activeEffect());
        Identifier season = dev.features.visuals.world.SeasonGrade.activeEffect();
        if (season != null && failedPostEffects.contains(season)) dev.features.visuals.world.SeasonGrade.reportFailure();
        else if (season != null) {
            var renderer = (GameRenderer) (Object) this;
            dev.gfx.world.SeasonWater.prepareMask(renderer.mainRenderTarget());
            add.accept(85, season);
        }
        Identifier effect = Shader.activeEffect();
        if (effect != null && failedPostEffects.contains(effect)) Shader.reportFailure(effect);
        else add.accept(80, effect);
        add.accept(90, dev.features.visuals.world.Bloom.activeEffect());
        add.accept(91, dev.gfx.world.angel.AngelBloom.activeEffect());
        for (java.util.List<Identifier> ids : ordered.values()) requestedPostEffects.addAll(ids);
    }
}
