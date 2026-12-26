package dev.features.visuals.screen.island;

import java.util.ArrayList;
import java.util.List;

/**
 * A value moved by SwiftUI-style springs: {@code response} is the undamped period in seconds,
 * {@code damping} the damping ratio. A new target keeps the current value and speed, so an
 * interrupted motion never jumps. Targets can be scheduled for later (a delay, or a retarget
 * "through idle" partway into a transition).
 */
public final class IslandSpring {
    private static final double STEP = 1 / 480.0;

    public record Config(double response, double damping) {
        public static final Config INSTANT = new Config(0, 1);
    }

    private record Segment(double at, double target, Config config) {
    }

    private double value;
    private double velocity;
    private double target;
    private double stiffness;
    private double friction;
    private boolean instant = true;
    private final List<Segment> pending = new ArrayList<>(2);

    public IslandSpring(double value) {
        this.value = value;
        this.target = value;
    }

    public double get() {
        return value;
    }

    public double velocity() {
        return velocity;
    }

    public double target() {
        return pending.isEmpty() ? target : pending.getLast().target;
    }

    /** Jumps there, dropping any motion and anything scheduled. */
    public void snap(double to) {
        pending.clear();
        value = to;
        target = to;
        velocity = 0;
        instant = true;
    }

    /** Springs toward a value now, dropping anything scheduled. */
    public void to(double to, double now, Config config) {
        pending.clear();
        apply(to, config);
    }

    /** Springs toward a value from a moment on. Earlier scheduled targets still run first. */
    public void schedule(double to, double at, Config config) {
        pending.add(new Segment(at, to, config));
    }

    private void apply(double to, Config config) {
        target = to;
        if (config.response <= 0) {
            value = to;
            velocity = 0;
            instant = true;
            return;
        }
        instant = false;
        double omega = 2 * Math.PI / config.response;
        stiffness = omega * omega;
        friction = 2 * config.damping * omega;
    }

    public void step(double now, double dt) {
        while (!pending.isEmpty() && pending.getFirst().at <= now) {
            Segment segment = pending.removeFirst();
            apply(segment.target, segment.config);
        }
        if (instant) return;
        double left = Math.min(dt, 0.1);
        while (left > 0) {
            double h = Math.min(STEP, left);
            velocity += ((target - value) * stiffness - velocity * friction) * h;
            value += velocity * h;
            left -= h;
        }
        if (Math.abs(target - value) < 1.0e-4 && Math.abs(velocity) < 1.0e-3 && pending.isEmpty()) {
            value = target;
            velocity = 0;
        }
    }
}
