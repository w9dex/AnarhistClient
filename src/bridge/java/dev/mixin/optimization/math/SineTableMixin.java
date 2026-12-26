package dev.mixin.optimization.math;

import dev.optimization.CompactSine;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Mth.class)
public abstract class SineTableMixin {
    @Shadow
    @Final
    private static float[] SIN;

    @Overwrite
    public static float sin(double angle) {
        return CompactSine.EXACT ? CompactSine.sin(angle) : SIN[(int) ((long) (angle * 10430.378350470453) & 65535L)];
    }

    @Overwrite
    public static float cos(double angle) {
        return CompactSine.EXACT ? CompactSine.cos(angle) : SIN[(int) ((long) (angle * 10430.378350470453 + 16384.0) & 65535L)];
    }
}
