package dev.mixin.render;

import dev.features.visuals.world.ChunkAnimator;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LevelRenderer.class)
public abstract class ChunkAnimatorMixin {
    @Redirect(method = "extractSectionDrawGroups", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getRenderOrigin()Lnet/minecraft/core/BlockPos;"))
    private BlockPos ruhtles$animateOrigin(SectionRenderDispatcher.RenderSection section) {
        return ChunkAnimator.offset(section.getRenderOrigin(), ((RenderSectionAccessor) (Object) section).ruhtles$getUploadedTime(), Util.getMillis());
    }
}
