package dev.features.visuals.screen.island;

import dev.features.visuals.screen.island.IslandSpring.Config;

/**
 * Timing of every island transition. The numbers are islandcn's (MIT, github.com/opencoredev/islandcn,
 * lib/island/motion.ts), which were fitted frame by frame to recordings of the phone simulator.
 */
public final class IslandMotion {
    private IslandMotion() {
    }

    public enum Transition { APPEAR, EXPAND, APPEAR_EXPAND, SWAP, COLLAPSE, ALERT_COLLAPSE, SPLIT, UNSPLIT, DISMISS, RESIZE }

    /** How content comes in and goes out on a transition: presence springs, blur, scale and fade. */
    public record Content(Config enter, double enterDelay, Config exit, double exitDelay,
                          double blur, double enterBlur, double scale, double fade, double exitFade, double sharpen) {
    }

    public record Shape(Config edges, Config body, double bodyDelay, Config corner, double cornerDelay,
                        double viaIdle, Config retarget, Content content) {
    }

    private static Config c(double response, double damping) {
        return new Config(response, damping);
    }

    public static Shape of(Transition transition) {
        return switch (transition) {
            case APPEAR -> new Shape(c(0.483, 0.62), c(0.483, 0.62), 0, c(0.483, 0.62), 0, 0, null,
                new Content(c(0.45, 1), 0.07, c(0.12, 1), 0, 5.5, 12, 0.8, 1, 1, 1.2));
            case EXPAND -> new Shape(c(0.517, 0.824), c(0.497, 0.825), 0, c(0.448, 0.87), 0.018, 0, null,
                new Content(c(0.3, 1), 0.07, c(0.24, 1), 0.01, 9.5, 17, 0.9, 1.2, 0.5, 1));
            case APPEAR_EXPAND -> new Shape(c(0.54, 0.811), c(0.523, 0.817), 0, c(0.452, 0.865), 0.02, 0, null,
                new Content(c(0.36, 1), 0.02, c(0.06, 1), 0, 8, 12, 0.6, 1.8, 1, 0.85));
            case SWAP -> new Shape(c(0.498, 0.829), c(0.492, 0.832), 0.223, c(0.41, 0.888), 0.244, 0.223, null,
                new Content(c(0.36, 1), 0.252, c(0.33, 1), 0, 8, 12, 0.6, 1, 1.3, 1));
            case COLLAPSE -> new Shape(c(0.479, 0.894), c(0.453, 0.928), 0, c(0.449, 0.94), 0.01, 0.311, c(0.447, 1),
                new Content(c(0.5, 1), 0.36, c(0.22, 1), 0.017, 7.75, 8.3, 0.9, 2, 0.7, 1.1));
            case ALERT_COLLAPSE -> new Shape(c(0.535, 0.84), c(0.481, 0.908), 0, c(0.47, 0.86), 0.009, 0.29, c(0.527, 0.837),
                new Content(c(0.42, 1), 0.39, c(0.3, 0.8), 0.03, 10, 6.5, 0.9, 1.9, 0.8, 1.1));
            case SPLIT -> new Shape(c(0.505, 0.815), c(0.505, 0.815), 0, c(0.505, 0.815), 0, 0.215, null,
                new Content(c(0.36, 1), 0.31, c(0.3, 1), 0, 5.5, 8, 0.8, 0.8, 0.8, 1));
            case UNSPLIT -> new Shape(c(0.487, 0.794), c(0.5, 0.74), 0, c(0.5, 0.74), 0, 0.203, null,
                new Content(c(0.3, 1), 0.26, c(0.26, 1), 0, 6.5, 9, 0.8, 1, 0.8, 0.75));
            case DISMISS -> new Shape(c(0.432, 1.019), c(0.442, 0.97), 0, c(0.442, 0.97), 0, 0, null,
                new Content(c(0.2, 1), 0, c(0.2, 1), 0, 12, 6, 0.8, 0.8, 0.6, 1));
            case RESIZE -> new Shape(c(0.5, 0.82), c(0.5, 0.82), 0, c(0.5, 0.82), 0, 0, null,
                new Content(c(0.3, 1), 0.08, c(0.16, 1), 0, 5.5, 8, 0.85, 1, 1, 1));
        };
    }

    /** The detached capsule springs out of the pill on a split and pinches off. */
    public static final Config BUBBLE_SPLIT = c(0.376, 0.811);
    public static final double BUBBLE_SPLIT_DELAY = 0.345;
    public static final double BUBBLE_ENTER_DELAY = 0.32;
    public static final Config BUBBLE_ENTER = c(0.2, 1);
    public static final double BUBBLE_BLUR = 8;
    /** On unsplit the capsule's left edge closes the gap, then it slides under the sensor and is gone. */
    public static final Config BUBBLE_UNSPLIT = c(0.25, 1);
    public static final Config BUBBLE_UNSPLIT_SLIDE = c(0.42, 1);
    public static final double BUBBLE_UNSPLIT_ABSORB = 0.205;
    public static final Config BUBBLE_EXIT = c(0.08, 1);
    public static final double BUBBLE_EXIT_DELAY = 0.06;
    /** The top lifts a little while the island collapses, then settles. */
    public static final double COLLAPSE_LIFT = 1.4;
    public static final double COLLAPSE_LIFT_SETTLE = 0.454;
    public static final Config COLLAPSE_LIFT_BACK = c(0.28, 1);
    /** The expanded shadow eases in behind an opening shape. */
    public static final Config SHADOW_RAMP = c(0.36, 1);
    /** The keyline dims during a collapse and comes back. */
    public static final double KEYLINE_DIP = 0.15;
    public static final double KEYLINE_DIP_AT = 0.5;
    public static final double KEYLINE_BACK_AT = 1.1;
}
