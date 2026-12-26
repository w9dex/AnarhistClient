package dev.optimization;

import org.jspecify.annotations.Nullable;

public interface StateMemo {
    @Nullable Object ruhtles$state(Object owner);

    void ruhtles$state(Object state, Object owner);
}
