package dev.mixin.optimization;

import com.mojang.blaze3d.systems.ScissorState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ScissorState.class)
public abstract class ScissorEqualityMixin {
    @Shadow
    private boolean enabled;
    @Shadow
    private int x;
    @Shadow
    private int y;
    @Shadow
    private int width;
    @Shadow
    private int height;

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (other == null || other.getClass() != getClass()) return false;
        ScissorEqualityMixin that = (ScissorEqualityMixin) other;
        return enabled == that.enabled && x == that.x && y == that.y && width == that.width && height == that.height;
    }

    @Override
    public int hashCode() {
        int hash = enabled ? 1 : 0;
        hash = 31 * hash + x;
        hash = 31 * hash + y;
        hash = 31 * hash + width;
        return 31 * hash + height;
    }
}
