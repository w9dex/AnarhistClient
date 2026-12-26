package dev.core.module;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Temporary locks on modules (user scripts: block(module, ticks), suppress(module) { }). A locked module can't be turned
 * on and its event handlers are skipped by the event bus while the lock holds. Game thread only.
 */
public final class ModuleLocks {
    private static final Map<Module, Long> UNTIL = new IdentityHashMap<>();
    private static final Map<Module, Integer> HELD = new IdentityHashMap<>();
    private static long tick;
    /** Fast path for the event bus: false while nothing is locked. */
    public static volatile boolean any;

    private ModuleLocks() {
    }

    public static void block(Module module, int ticks) {
        long until = tick + Math.max(1, ticks);
        UNTIL.merge(module, until, Math::max);
        any = true;
    }

    public static void hold(Module module) {
        HELD.merge(module, 1, Integer::sum);
        any = true;
    }

    public static void release(Module module) {
        HELD.computeIfPresent(module, (m, n) -> n <= 1 ? null : n - 1);
        refresh();
    }

    public static void unblock(Module module) {
        UNTIL.remove(module);
        HELD.remove(module);
        refresh();
    }

    public static boolean blocked(Object owner) {
        if (!any || !(owner instanceof Module module)) return false;
        if (HELD.containsKey(module)) return true;
        Long until = UNTIL.get(module);
        return until != null && until > tick;
    }

    public static void tick() {
        tick++;
        if (!UNTIL.isEmpty()) UNTIL.values().removeIf(until -> until <= tick);
        refresh();
    }

    private static void refresh() {
        any = !UNTIL.isEmpty() || !HELD.isEmpty();
    }
}
