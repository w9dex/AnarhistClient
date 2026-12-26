package dev.mixin.optimization.chunk;

import dev.optimization.UploadWait;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

public final class UploadWaitMixin {
    private UploadWaitMixin() {
    }

    @Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$CompileTask")
    public abstract static class Compile {
        @Redirect(method = "doTask", require = 0, at = @At(value = "INVOKE", target = "Ljava/lang/Thread;onSpinWait()V"))
        private void ruhtles$parkWhileFull() {
            UploadWait.pause();
        }
    }

    @Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$ResortTransparencyTask")
    public abstract static class Resort {
        @Redirect(method = "doTask", require = 0, at = @At(value = "INVOKE", target = "Ljava/lang/Thread;onSpinWait()V"))
        private void ruhtles$parkWhileFull() {
            UploadWait.pause();
        }
    }
}
