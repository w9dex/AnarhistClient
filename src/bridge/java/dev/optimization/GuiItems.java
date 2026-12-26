package dev.optimization;

import dev.features.misc.Optimization;

public final class GuiItems {
    private static long last;
    private static boolean refresh = true;

    private GuiItems() {
    }

    public static void decide() {
        long now = System.nanoTime();
        refresh = !Optimization.running() || HudCache.active() || now - last >= HudCache.refreshNs(now);
        if (refresh) last = now;
    }

    public static boolean refresh() {
        return refresh;
    }
}
