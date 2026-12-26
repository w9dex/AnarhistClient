package dev.mixin.optimization.block;

import dev.optimization.TickMemo;
import net.minecraft.world.level.BaseSpawner;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BaseSpawner.class)
public abstract class SpawnerMemoMixin implements TickMemo {
    @Unique
    private @Nullable Object ruhtles$value;
    @Unique
    private long ruhtles$tick = Long.MIN_VALUE;

    @Override
    public @Nullable Object ruhtles$remembered(long tick) {
        return ruhtles$tick == tick ? ruhtles$value : null;
    }

    @Override
    public void ruhtles$remember(Object value, long tick) {
        ruhtles$value = value;
        ruhtles$tick = tick;
    }
}
