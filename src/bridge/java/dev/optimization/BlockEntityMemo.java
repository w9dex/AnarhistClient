package dev.optimization;

import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public interface BlockEntityMemo {
    @Nullable BlockState ruhtles$checkedState();

    boolean ruhtles$valid();

    void ruhtles$valid(BlockState state, boolean valid);

    long ruhtles$rangeTick();

    boolean ruhtles$inRange();

    void ruhtles$inRange(boolean inRange, long tick);

    @Nullable Object ruhtles$pair(long tick);

    void ruhtles$pair(Object pair, long tick);

    long ruhtles$lightTick();

    int ruhtles$light();

    void ruhtles$light(int light, long tick);

    long ruhtles$baseLightTick();

    int ruhtles$baseLight();

    void ruhtles$baseLight(int light, long tick);
}
