package dev.mixin.optimization.math;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
public abstract class LevelHeightMixin implements LevelHeightAccessor {
    @Unique
    private int ruhtles$minY;
    @Unique
    private int ruhtles$maxY;
    @Unique
    private int ruhtles$height;

    @Shadow
    public abstract DimensionType dimensionType();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ruhtles$rememberHeight(CallbackInfo ci) {
        DimensionType type = dimensionType();
        ruhtles$minY = type.minY();
        ruhtles$height = type.height();
        ruhtles$maxY = ruhtles$minY + ruhtles$height - 1;
    }

    @Override
    public int getMinY() {
        return ruhtles$minY;
    }

    @Override
    public int getHeight() {
        return ruhtles$height;
    }

    @Override
    public int getMaxY() {
        return ruhtles$maxY;
    }

    @Override
    public int getMinSectionY() {
        return ruhtles$minY >> 4;
    }

    @Override
    public int getMaxSectionY() {
        return ruhtles$maxY >> 4;
    }

    @Override
    public int getSectionsCount() {
        return (ruhtles$maxY >> 4) - (ruhtles$minY >> 4) + 1;
    }

    @Override
    public int getSectionIndex(int blockY) {
        return (blockY >> 4) - (ruhtles$minY >> 4);
    }

    @Override
    public boolean isInsideBuildHeight(BlockPos pos) {
        int y = pos.getY();
        return y >= ruhtles$minY && y <= ruhtles$maxY;
    }

    @Override
    public boolean isInsideBuildHeight(int blockY) {
        return blockY >= ruhtles$minY && blockY <= ruhtles$maxY;
    }

    @Override
    public boolean isOutsideBuildHeight(BlockPos pos) {
        int y = pos.getY();
        return y < ruhtles$minY || y > ruhtles$maxY;
    }

    @Override
    public boolean isOutsideBuildHeight(int blockY) {
        return blockY < ruhtles$minY || blockY > ruhtles$maxY;
    }
}
