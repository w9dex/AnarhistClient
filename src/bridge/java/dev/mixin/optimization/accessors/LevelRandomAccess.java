package dev.mixin.optimization.accessors;

import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Level.class)
public interface LevelRandomAccess {
    @Accessor
    int getRandValue();

    @Accessor
    void setRandValue(int value);
}
