package dev.mixin.optimization.entity;

import dev.optimization.ParallelModels;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(ModelFeatureRenderer.class)
public abstract class ParallelModelMixin {
    @Unique
    private final List<ParallelModels.Job> ruhtles$jobs = new ArrayList<>();

    @Inject(method = "buildGroup", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void ruhtles$parallel(FeatureFrameContext context, List<ModelFeatureRenderer.Submit<?>> submits, CallbackInfo ci) {
        if (!ParallelModels.wanted(submits.size())) return;
        ParallelModels.begin();
        ruhtles$jobs.clear();
        for (ModelFeatureRenderer.Submit<?> submit : submits) {
            if (submit.sheetedDecalPose() != null || submit.uvMapping() != null) {
                ruhtles$jobs.add(null);
                continue;
            }
            Model model = submit.model();
            model.setupAnim(submit.state());
            ruhtles$jobs.add(ParallelModels.snapshot(model, submit.pose(), submit.lightCoords(), submit.overlayCoords(), submit.tintedColor()));
        }
        Throwable failure = ParallelModels.build();
        if (failure != null) throw new ReportedException(CrashReport.forThrowable(failure, "Building entity models"));
        for (int index = 0; index < submits.size(); index++) {
            ModelFeatureRenderer.Submit<?> submit = submits.get(index);
            ParallelModels.Job job = ruhtles$jobs.get(index);
            if (job == null) ((PrepareModelInvoker) (Object) this).ruhtles$prepare(submit);
            else ParallelModels.emit(job, ((VertexBuilderInvoker) (Object) this).ruhtles$builder(submit.renderType()));
        }
        ci.cancel();
    }
}
