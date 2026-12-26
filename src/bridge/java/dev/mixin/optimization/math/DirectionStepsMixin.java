package dev.mixin.optimization.math;

import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.RandomSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Direction.class)
public abstract class DirectionStepsMixin {
    @Shadow
    @Final
    private static Direction[] VALUES;
    @Shadow
    @Final
    private int oppositeIndex;

    @Unique
    private int ruhtles$stepX;
    @Unique
    private int ruhtles$stepY;
    @Unique
    private int ruhtles$stepZ;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ruhtles$rememberSteps(String enumName, int ordinal, int data3d, int oppositeIndex, int data2d, String name, Direction.AxisDirection axisDirection,
                                       Direction.Axis axis, Vec3i normal, CallbackInfo ci) {
        ruhtles$stepX = normal.getX();
        ruhtles$stepY = normal.getY();
        ruhtles$stepZ = normal.getZ();
    }

    @Overwrite
    public int getStepX() {
        return ruhtles$stepX;
    }

    @Overwrite
    public int getStepY() {
        return ruhtles$stepY;
    }

    @Overwrite
    public int getStepZ() {
        return ruhtles$stepZ;
    }

    @Overwrite
    public Direction getOpposite() {
        return VALUES[oppositeIndex];
    }

    @Overwrite
    public static Direction getRandom(RandomSource random) {
        return VALUES[random.nextInt(VALUES.length)];
    }
}
