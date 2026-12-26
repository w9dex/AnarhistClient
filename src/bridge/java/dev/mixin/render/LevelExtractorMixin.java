package dev.mixin.render;

import dev.boot.Ruhtles;
import dev.core.event.render.Render3DEvent;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.SimpleGizmoCollector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
    @Shadow @Final private SimpleGizmoCollector mainThreadGizmos;

    @Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractGizmos()V"))
    private void onRender3D(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        try (Gizmos.TemporaryCollection ignored = Gizmos.withCollector(mainThreadGizmos)) {
            Ruhtles.EVENT_BUS.post(Render3DEvent.get(camera, worldPartialTicks));
        }
    }
}
