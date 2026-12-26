package dev.optimization;

import org.jspecify.annotations.Nullable;

public interface TickMemo {
    @Nullable Object ruhtles$remembered(long tick);

    void ruhtles$remember(Object value, long tick);
}
