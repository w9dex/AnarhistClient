package dev.optimization;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.features.misc.Optimization;

import java.util.ArrayList;
import java.util.List;

public final class PosePool {
    private static final List<PoseStack.Pose> POSES = new ArrayList<>();
    private static int used;
    private static Thread renderThread;

    private PosePool() {
    }

    public static void newFrame() {
        used = 0;
        renderThread = Thread.currentThread();
    }

    public static boolean active() {
        return Thread.currentThread() == renderThread && Optimization.running();
    }

    public static PoseStack.Pose copy(PoseStack.Pose pose) {
        if (used == POSES.size()) POSES.add(pose.copy());
        else POSES.get(used).set(pose);
        return POSES.get(used++);
    }
}
