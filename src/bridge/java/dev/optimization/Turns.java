package dev.optimization;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import dev.features.misc.Optimization;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

public final class Turns {
    private static final Quaternionf TURN = new Quaternionf();

    private Turns() {
    }

    public static @Nullable Quaternionf degrees(Axis axis, float degrees) {
        if (!Optimization.running() || !RenderSystem.isOnRenderThread()) return null;
        float radians = degrees * Mth.DEG_TO_RAD;
        if (axis == Axis.YP) return TURN.rotationY(radians);
        if (axis == Axis.XP) return TURN.rotationX(radians);
        if (axis == Axis.ZP) return TURN.rotationZ(radians);
        if (axis == Axis.YN) return TURN.rotationY(-radians);
        if (axis == Axis.XN) return TURN.rotationX(-radians);
        if (axis == Axis.ZN) return TURN.rotationZ(-radians);
        return null;
    }
}
