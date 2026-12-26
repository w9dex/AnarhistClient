package dev.features.visuals.warden;

import java.util.Locale;
import java.util.regex.Pattern;

/** Ported from Britva: what the server nameplate over a Warden chest says, turned into a countdown. */
public final class WardenChestTimer {
    private static final Pattern TIMER = Pattern.compile("(?<!\\d)(\\d{1,3}):(\\d{2})(?!\\d)");
    private static final Pattern READY = Pattern.compile("(?U)\\b(?:готов(?:о|а|ы)?|открыт(?:о|а|ы|ый)?)\\b");

    public enum Kind { READY, UNAVAILABLE, TIMER }

    public record Signal(Kind kind, int seconds) {
    }

    public enum Status {
        READY(0xFF73E69C), SOON(0xFFFFD35A), WAITING(0xFFFF6969), UNAVAILABLE(0xFFFF6969);

        public final int color;

        Status(int color) {
            this.color = color;
        }
    }

    private long lastSeen;
    private long readyAt;
    private int lastSeconds = -1;
    private Kind kind;
    private boolean confirmed;

    public static Signal parse(String text) {
        if (text == null) return null;
        String name = text.replaceAll("(?i)§[0-9a-fk-orx]", "").toLowerCase(Locale.ROOT);
        if (name.contains("сундук испытаний") || name.contains("сундук заперт")) return new Signal(Kind.UNAVAILABLE, 0);
        var match = TIMER.matcher(name);
        if (match.find()) {
            int seconds = Integer.parseInt(match.group(2));
            if (seconds < 60) return new Signal(Kind.TIMER, Integer.parseInt(match.group(1)) * 60 + seconds);
        }
        if (name.contains("не готов") || name.contains("не открыт") || name.contains("недоступ") || name.contains("закрыт")
            || name.contains("пуст") || name.contains("разграблен") || name.contains("забран")) return new Signal(Kind.UNAVAILABLE, 0);
        if (READY.matcher(name).find() || name.contains("можно открыть")) return new Signal(Kind.READY, 0);
        return null;
    }

    public static Signal prefer(Signal a, Signal b) {
        return a.kind.ordinal() >= b.kind.ordinal() ? a : b;
    }

    public void observe(Signal signal, long now) {
        lastSeen = now;
        if (signal.kind == Kind.TIMER) {
            if (kind != Kind.TIMER || lastSeconds != signal.seconds || readyAt <= now && signal.seconds > 0) readyAt = now + signal.seconds * 1000L;
            lastSeconds = signal.seconds;
            confirmed = false;
        } else {
            readyAt = now;
            lastSeconds = -1;
            confirmed = signal.kind == Kind.READY;
        }
        kind = signal.kind;
    }

    public Status status(long now, int soonSeconds) {
        if (kind == Kind.UNAVAILABLE) return Status.UNAVAILABLE;
        long remaining = remaining(now);
        return remaining == 0 ? Status.READY : remaining <= soonSeconds * 1000L ? Status.SOON : Status.WAITING;
    }

    public long remaining(long now) {
        return Math.max(0L, readyAt - now);
    }

    public boolean stale(long now) {
        return now - lastSeen > 2000L && now > readyAt + 60_000L;
    }

    public boolean forgotten(long now) {
        return now - lastSeen > 600_000L;
    }

    public String label(long now) {
        if (kind == Kind.UNAVAILABLE) return "Недоступен";
        long seconds = (remaining(now) + 999L) / 1000L;
        return seconds == 0 ? (confirmed ? "Готов" : "Готов?") : String.format(Locale.ROOT, "%02d:%02d", seconds / 60L, seconds % 60L);
    }
}
