package dev.mixin.optimization.entity;

import dev.optimization.RendererMemo;
import dev.optimization.StateMemo;
import dev.optimization.TickMemo;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
public abstract class EntityMemoMixin implements RendererMemo, StateMemo, TickMemo {
    @Unique
    private @Nullable Object ruhtles$renderer;
    @Unique
    private @Nullable Object ruhtles$rendererSource;

    @Override
    public @Nullable Object ruhtles$renderer(Object source) {
        return ruhtles$rendererSource == source ? ruhtles$renderer : null;
    }

    @Override
    public void ruhtles$renderer(Object renderer, Object source) {
        ruhtles$renderer = renderer;
        ruhtles$rendererSource = source;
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

    @Unique
    private @Nullable Object ruhtles$remembered;
    @Unique
    private long ruhtles$rememberedTick = Long.MIN_VALUE;

    @Override
    public @Nullable Object ruhtles$remembered(long tick) {
        return ruhtles$rememberedTick == tick ? ruhtles$remembered : null;
    }

    @Override
    public void ruhtles$remember(Object value, long tick) {
        ruhtles$remembered = value;
        ruhtles$rememberedTick = tick;
    }
}
