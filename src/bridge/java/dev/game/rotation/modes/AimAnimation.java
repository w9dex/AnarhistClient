package dev.game.rotation.modes;

public final class AimAnimation {

    @FunctionalInterface
    public interface Easing {
        double ease(double value);
    }

    public static final Easing LINEAR = value -> value;
    public static final Easing CUBIC_OUT = value -> 1.0D - Math.pow(1.0D - value, 3.0D);
    public static final Easing SINE_OUT = value -> Math.sin(value * Math.PI / 2.0D);
    public static final Easing BACK_OUT_SMOOTH = value -> 1.0D + 2.70158D * Math.pow(value - 1.0D, 3.0D) + 1.70158D * Math.pow(value - 1.0D, 2.0D);
    public static final Easing BOUNCE_OUT = x -> {
        double n1 = 7.5625D;
        double d1 = 2.75D;
        if (x < 1.0D / d1) {
            return n1 * Math.pow(x, 2.0D);
        } else if (x < 2.0D / d1) {
            return n1 * Math.pow(x - 1.5D / d1, 2.0D) + 0.75D;
        } else {
            return x < 2.5D / d1 ? n1 * Math.pow(x - 2.25D / d1, 2.0D) + 0.9375D : n1 * Math.pow(x - 2.625D / d1, 2.0D) + 0.984375D;
        }
    };

    private long start;
    private double duration = 250.0D;
    private double fromValue;
    private double toValue;
    private double value;
    private Easing easing = LINEAR;

    public AimAnimation run(double valueTo, double duration, Easing easing) {
        this.easing = easing;
        this.duration = duration * 1000.0D;
        this.start = System.currentTimeMillis();
        this.fromValue = this.value;
        this.toValue = valueTo;
        return this;
    }

    public boolean update() {
        boolean alive = !isFinished();
        if (alive) {
            this.value = interpolate(fromValue, toValue, easing.ease(calculatePart()));
        } else {
            this.start = 0L;
            this.value = toValue;
        }
        return alive;
    }

    public boolean isFinished() {
        return calculatePart() >= 1.0D;
    }

    public double calculatePart() {
        if (duration <= 0) return 1.0D;
        return (double) (System.currentTimeMillis() - start) / duration;
    }

    private static double interpolate(double start, double end, double pct) {
        return start + (end - start) * pct;
    }

    public float get() {
        update();
        return (float) value;
    }
}
