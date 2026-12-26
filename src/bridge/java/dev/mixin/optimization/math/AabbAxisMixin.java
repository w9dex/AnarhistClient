package dev.mixin.optimization.math;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(AABB.class)
public abstract class AabbAxisMixin {
    @Shadow
    @Final
    public double minX;
    @Shadow
    @Final
    public double minY;
    @Shadow
    @Final
    public double minZ;
    @Shadow
    @Final
    public double maxX;
    @Shadow
    @Final
    public double maxY;
    @Shadow
    @Final
    public double maxZ;

    @Overwrite
    public double min(Direction.Axis axis) {
        int index = axis.ordinal();
        return index == 0 ? minX : index == 1 ? minY : minZ;
    }

    @Overwrite
    public double max(Direction.Axis axis) {
        int index = axis.ordinal();
        return index == 0 ? maxX : index == 1 ? maxY : maxZ;
    }
}
