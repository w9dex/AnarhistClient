package dev.core.hide;

/**
 * Central panic kill-switch for the client. A running JVM cannot unload mixins, so instead of removing them we make
 * every hook go silent: {@link #active} starts {@code true} and is flipped to {@code false} once by {@code .unhook}.
 *
 * <p>The event bus ({@link dev.core.event.bus.EventBus#post}) drops every event while {@code active} is {@code false},
 * which stops the whole event-driven surface of the client at once. The few mixins that act without going through the
 * bus check {@link #active} at the top of their handler and skip. Config saving ({@link dev.core.config.ConfigManager})
 * is also gated so nothing rewrites the (now stashed) data folder after the switch is thrown.
 *
 * <p>There is no re-hook: the move is one-shot and the data folder comes back on the next launch (see {@link Stash}).
 */
public final class Hooks {
    /** True while the client runs normally. {@code .unhook} sets it false; it is never set back within a run. */
    public static volatile boolean active = true;

    private Hooks() {
    }

    public static boolean isActive() {
        return active;
    }
}
