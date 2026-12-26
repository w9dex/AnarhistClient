package dev.game.net;

public final class GameTimer {
    private static float base = 1;
    private static float override = 0;

    private GameTimer() {
    }

    public static float speed() {
        return override > 0 ? override : base;
    }

    public static void setBase(float value) {
        base = Math.max(0.01F, value);
    }

    public static void resetBase() {
        base = 1;
    }

    public static void set(float value) {
        override = Math.max(0.01F, value);
    }

    public static void reset() {
        override = 0;
    }
}
