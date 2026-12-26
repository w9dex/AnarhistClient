package dev.game.rotation;

import net.minecraft.util.Mth;

import java.util.Objects;
import java.util.function.Supplier;

public final class RotationRequest {

    Rotation target;
    int priority = Integer.MIN_VALUE;
    boolean silent = true;
    MoveFix moveFix = MoveFix.FREE;
    boolean gcd = true;
    float yawSpeed = 180;
    float pitchSpeed = 180;
    int timeout = 5;
    float returnSpeed = 0.35f;
    RotationDriver driver = RotationDriver.STEP;
    RotationDriver returnDriver = null;
    JitterSource jitter = JitterSource.NONE;
    float moveYaw = Float.NaN;
    float returnDone = Float.NaN;

    public RotationRequest(Rotation target) {
        this.target = Objects.requireNonNull(target, "target");
    }

    public RotationRequest target(Rotation target) {
        this.target = Objects.requireNonNull(target, "target");
        return this;
    }

    public RotationRequest priority(int priority) {
        this.priority = priority;
        return this;
    }

    public RotationRequest silent(boolean silent) {
        this.silent = silent;
        return this;
    }

    public RotationRequest moveFix(MoveFix moveFix) {
        this.moveFix = Objects.requireNonNull(moveFix, "moveFix");
        return this;
    }

    public RotationRequest moveYaw(float yaw) {
        this.moveYaw = yaw;
        return this;
    }

    public RotationRequest gcd(boolean gcd) {
        this.gcd = gcd;
        return this;
    }

    public RotationRequest speed(float yaw, float pitch) {
        this.yawSpeed = yaw;
        this.pitchSpeed = pitch;
        return this;
    }

    public RotationRequest speed(float speed) {
        return speed(speed, speed);
    }

    public RotationRequest timeout(int ticks) {
        this.timeout = Math.max(1, ticks);
        return this;
    }

    public RotationRequest returnDone(float degrees) {
        this.returnDone = degrees;
        return this;
    }

    public RotationRequest returnSpeed(float speed) {
        this.returnSpeed = Mth.clamp(speed, 0.01f, 1.0f);
        return this;
    }

    public RotationRequest driver(RotationDriver driver) {
        this.driver = Objects.requireNonNull(driver, "driver");
        return this;
    }

    public RotationRequest returnDriver(RotationDriver driver) {
        this.returnDriver = driver;
        return this;
    }

    public RotationRequest external(Supplier<Rotation> source) {
        return driver(RotationDriver.external(source));
    }

    public RotationRequest jitter(JitterSource jitter) {
        this.jitter = Objects.requireNonNull(jitter, "jitter");
        return this;
    }

    public RotationRequest jitter(float yaw, float pitch) {
        return jitter(JitterSource.random(yaw, pitch));
    }

    public boolean submit() {
        return RotationProcess.get().submit(this);
    }
}
