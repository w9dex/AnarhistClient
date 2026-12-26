package dev.mixin.optimization.block;

import dev.optimization.BlockEntityMemo;
import dev.optimization.StateMemo;
import dev.optimization.TickMemo;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockEntity.class)
public abstract class BlockEntityMemoMixin implements BlockEntityMemo, TickMemo, StateMemo {
    @Unique
    private @Nullable BlockState ruhtles$checkedState;
    @Unique
    private boolean ruhtles$valid;
    @Unique
    private long ruhtles$rangeTick = Long.MIN_VALUE;
    @Unique
    private boolean ruhtles$inRange;
    @Unique
    private @Nullable Object ruhtles$pair;
    @Unique
    private long ruhtles$pairTick = Long.MIN_VALUE;
    @Unique
    private long ruhtles$lightTick = Long.MIN_VALUE;
    @Unique
    private int ruhtles$light;
    @Unique
    private long ruhtles$baseLightTick = Long.MIN_VALUE;
    @Unique
    private int ruhtles$baseLight;
    @Unique
    private @Nullable Object ruhtles$remembered;
    @Unique
    private long ruhtles$rememberedTick = Long.MIN_VALUE;

    @Override
    public @Nullable BlockState ruhtles$checkedState() {
        return ruhtles$checkedState;
    }

    @Override
    public boolean ruhtles$valid() {
        return ruhtles$valid;
    }

    @Override
    public void ruhtles$valid(BlockState state, boolean valid) {
        ruhtles$checkedState = state;
        ruhtles$valid = valid;
    }

    @Override
    public long ruhtles$rangeTick() {
        return ruhtles$rangeTick;
    }

    @Override
    public boolean ruhtles$inRange() {
        return ruhtles$inRange;
    }

    @Override
    public void ruhtles$inRange(boolean inRange, long tick) {
        ruhtles$inRange = inRange;
        ruhtles$rangeTick = tick;
    }

    @Override
    public @Nullable Object ruhtles$pair(long tick) {
        return ruhtles$pairTick == tick ? ruhtles$pair : null;
    }

    @Override
    public void ruhtles$pair(Object pair, long tick) {
        ruhtles$pair = pair;
        ruhtles$pairTick = tick;
    }

    @Override
    public long ruhtles$lightTick() {
        return ruhtles$lightTick;
    }

    @Override
    public int ruhtles$light() {
        return ruhtles$light;
    }

    @Override
    public void ruhtles$light(int light, long tick) {
        ruhtles$light = light;
        ruhtles$lightTick = tick;
    }

    @Override
    public long ruhtles$baseLightTick() {
        return ruhtles$baseLightTick;
    }

    @Override
    public int ruhtles$baseLight() {
        return ruhtles$baseLight;
    }

    @Override
    public void ruhtles$baseLight(int light, long tick) {
        ruhtles$baseLight = light;
        ruhtles$baseLightTick = tick;
    }

    @Override
    public @Nullable Object ruhtles$remembered(long tick) {
        return ruhtles$rememberedTick == tick ? ruhtles$remembered : null;
    }

    @Override
    public void ruhtles$remember(Object value, long tick) {
        ruhtles$remembered = value;
        ruhtles$rememberedTick = tick;
    }

    @Unique
    private @Nullable Object ruhtles$pooledState;
    @Unique
    private @Nullable Object ruhtles$pooledOwner;

    @Override
    public @Nullable Object ruhtles$state(Object owner) {
        return ruhtles$pooledOwner == owner ? ruhtles$pooledState : null;
    }

    @Override
    public void ruhtles$state(Object state, Object owner) {
        ruhtles$pooledState = state;
        ruhtles$pooledOwner = owner;
    }
}
