package dev.features.combat.aura;

public final class SprintControl {
    public enum Mode {
        NONE,
        STOP,
        W_TAP,
        MOVE_ZERO,
        MOVE_STOP
    }

    private static Mode mode = Mode.NONE;

    private SprintControl() {
    }

    public static void request(Mode next) {
        if (next.ordinal() > mode.ordinal()) mode = next;
    }

    public static Mode mode() {
        return mode;
    }

    public static void clear() {
        mode = Mode.NONE;
    }
}
