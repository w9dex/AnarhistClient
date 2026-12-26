package dev.mixin.optimization.chunk;

import dev.mixin.optimization.accessors.SectionTaskAccess;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionTaskDynamicQueue;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

@Mixin(SectionTaskDynamicQueue.class)
public abstract class TaskQueueMixin {
    @Shadow
    @Final
    private List<SectionRenderDispatcher.RenderSection.SectionTask> tasks;
    @Shadow
    private int recompileQuota;

    @Overwrite
    public synchronized SectionRenderDispatcher.RenderSection.@Nullable SectionTask poll(Vec3 cameraPos) {
        List<SectionRenderDispatcher.RenderSection.SectionTask> list = tasks;
        int size = list.size();
        int kept = 0;
        int bestInitial = -1;
        int bestRecompile = -1;
        double initialDistance = Double.MAX_VALUE;
        double recompileDistance = Double.MAX_VALUE;
        for (int index = 0; index < size; index++) {
            SectionRenderDispatcher.RenderSection.SectionTask task = list.get(index);
            if (((SectionTaskAccess) task).ruhtles$cancelled().get()) continue;
            if (kept != index) list.set(kept, task);
            double distance = task.getRenderOrigin().distToCenterSqr(cameraPos);
            if (task.isRecompile()) {
                if (distance < recompileDistance) {
                    recompileDistance = distance;
                    bestRecompile = kept;
                }
            } else if (distance < initialDistance) {
                initialDistance = distance;
                bestInitial = kept;
            }
            kept++;
        }
        if (kept < size) list.subList(kept, size).clear();
        boolean hasRecompile = bestRecompile >= 0;
        boolean hasInitial = bestInitial >= 0;
        if (!hasRecompile || hasInitial && (recompileQuota <= 0 || !(recompileDistance < initialDistance))) {
            recompileQuota = 2;
            return ruhtles$take(list, bestInitial);
        }
        recompileQuota--;
        return ruhtles$take(list, bestRecompile);
    }

    private static SectionRenderDispatcher.RenderSection.@Nullable SectionTask ruhtles$take(List<SectionRenderDispatcher.RenderSection.SectionTask> list, int index) {
        if (index < 0) return null;
        int last = list.size() - 1;
        SectionRenderDispatcher.RenderSection.SectionTask task = list.get(index);
        list.set(index, list.get(last));
        list.remove(last);
        return task;
    }
}
