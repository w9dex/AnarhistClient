package dev.mixin.optimization.cull;

import dev.features.misc.Optimization;
import dev.optimization.EntityOcclusion;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
public abstract class OcclusionMixin {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;
    @Shadow
    private @Nullable ClientLevel level;

    @Inject(method = "applyFrustum", at = @At("RETURN"))
    private void ruhtles$rememberVisible(Frustum frustum, CallbackInfo ci) {
        EntityOcclusion.capture(levelRenderer.visibleSections());
    }

    @Inject(method = "isEntityVisible", at = @At("RETURN"), cancellable = true)
    private void ruhtles$behindWalls(Entity entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks, long chunkFadeDuration,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || level == null || level.isOutsideBuildHeight(entity.getBlockY())) return;
        if (Optimization.occlusion(entity) && EntityOcclusion.hidden(entity)) cir.setReturnValue(false);
    }
}
