package dev.optimization;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.render.RenderHudEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Measures how long each module keeps the game waiting. Every bit of work a module does starts as an event handler,
 * so the bus is the one place where all of it can be timed from, and {@link dev.core.event.bus.EventBus} asks here
 * around every call it makes.
 *
 * <p>Off by default and read as a plain field, so a frame that is not being measured pays for one field read per
 * handler and nothing else.
 */
public final class FrameProfiler {
    /** Read once per handler call on the hot path; {@code volatile} so turning it on is seen by the render thread. */
    public static volatile boolean active;

    private static final Map<Object, Entry> ENTRIES = new IdentityHashMap<>();
    private static long startedAt;
    private static int frames;

    private static final class Entry {
        long nanos;
        int calls;
    }

    /** One module's share of the measured frames. */
    public record Row(String name, float millisPerFrame, int callsPerFrame, float share) {
    }

    private FrameProfiler() {
    }

    public static void install() {
        Ruhtles.EVENT_BUS.subscribe(FrameProfiler.class);
    }

    /**
     * Records what a handler cost. Called from the bus on the render and tick threads, so the map is guarded; the
     * lock is only ever taken while measuring.
     */
    public static void spent(@Nullable Object owner, long nanos) {
        Object key = owner == null ? FrameProfiler.class : owner;
        synchronized (ENTRIES) {
            Entry entry = ENTRIES.computeIfAbsent(key, o -> new Entry());
            entry.nanos += nanos;
            entry.calls++;
        }
    }

    public static synchronized void start() {
        synchronized (ENTRIES) {
            ENTRIES.clear();
        }
        frames = 0;
        startedAt = System.nanoTime();
        active = true;
    }

    public static synchronized void stop() {
        active = false;
    }

    public static boolean running() {
        return active;
    }

    public static int frames() {
        return frames;
    }

    public static float seconds() {
        return startedAt == 0 ? 0 : (System.nanoTime() - startedAt) / 1.0e9f;
    }

    /** The heaviest modules first, by the time they cost an average frame. */
    public static List<Row> top(int count) {
        List<Row> rows = new ArrayList<>();
        int measured = Math.max(1, frames);
        long total = 0;
        synchronized (ENTRIES) {
            for (Entry entry : ENTRIES.values()) total += entry.nanos;
            for (Map.Entry<Object, Entry> pair : ENTRIES.entrySet()) {
                Entry entry = pair.getValue();
                rows.add(new Row(name(pair.getKey()), entry.nanos / 1.0e6f / measured, Math.round(entry.calls / (float) measured),
                    total == 0 ? 0 : entry.nanos / (float) total));
            }
        }
        rows.sort(Comparator.comparingDouble(Row::millisPerFrame).reversed());
        return rows.size() <= count ? rows : new ArrayList<>(rows.subList(0, count));
    }

    /** The time every measured module cost an average frame, together. */
    public static float totalMillisPerFrame() {
        int measured = Math.max(1, frames);
        long total = 0;
        synchronized (ENTRIES) {
            for (Entry entry : ENTRIES.values()) total += entry.nanos;
        }
        return total / 1.0e6f / measured;
    }

    private static String name(Object owner) {
        if (owner instanceof dev.core.module.Module module) return module.name;
        if (owner instanceof Class<?> klass) return klass.getSimpleName();
        return owner.getClass().getSimpleName();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private static void onHud(RenderHudEvent event) {
        if (active) frames++;
    }
}
