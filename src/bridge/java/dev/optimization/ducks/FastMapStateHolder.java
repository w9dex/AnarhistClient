package dev.optimization.ducks;

import dev.optimization.fastmap.FastMap;

public interface FastMapStateHolder<S> {
    void ruhtles$setStateMap(FastMap<S> stateMap, int tableIndex);
}
