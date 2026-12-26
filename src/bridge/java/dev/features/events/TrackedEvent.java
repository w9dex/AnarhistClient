package dev.features.events;

import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class TrackedEvent {
    public enum Phase {
        UPCOMING("Soon"), ACTIVE("Active"), OPEN("Open"), ENDED("Ended");

        public final String title;

        Phase(String title) {
            this.title = title;
        }
    }

    public final EventKind kind;
    public final String server;
    public Phase phase = Phase.ACTIVE;
    public long deadline;
    public @Nullable Vec3 position;
    public long updated = System.currentTimeMillis();

    TrackedEvent(EventKind kind, String server) {
        this.kind = kind;
        this.server = server;
    }

    public String key() {
        return kind.name() + "#" + server;
    }

    public String label() {
        return dev.ui.kit.Lang.tr(kind.title) + (server.isEmpty() ? "" : " #" + server);
    }

    /** Seconds left on the announced timer, or -1 when there is none. */
    public long secondsLeft() {
        return deadline == 0 ? -1 : Math.max(0, (deadline - System.currentTimeMillis()) / 1000);
    }

    public static String clock(long seconds) {
        if (seconds < 0) return "";
        return seconds >= 3600 ? seconds / 3600 + ":" + String.format("%02d:%02d", seconds / 60 % 60, seconds % 60)
            : seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }
}
