package dev.ui.kit;

public final class Spring {
    private static final float STEP = 1 / 240f;

    private float value;
    private float velocity;

    public Spring(float value) {
        this.value = value;
    }

    public float update(float target, float delta, float stiffness, float damping) {
        float left = Math.min(delta, 0.1f);
        while (left > 0) {
            float step = Math.min(STEP, left);
            velocity += ((target - value) * stiffness - velocity * damping) * step;
            value += velocity * step;
            left -= step;
        }

        if (Math.abs(target - value) < 0.0005f && Math.abs(velocity) < 0.005f) {
            value = target;
            velocity = 0;
        }

        return value;
    }

    public float get() {
        return value;
    }

    public float velocity() {
        return velocity;
    }

    public void set(float value) {
        this.value = value;
        velocity = 0;
    }

    public void kick(float velocity) {
        this.velocity += velocity;
    }
}
