package dev.ui.kit;

public final class Animation {
    private float value;

    public Animation(float value) {
        this.value = value;
    }

    public float update(float target, float delta, float speed) {
        value += (target - value) * (1 - (float) Math.exp(-speed * delta));
        if (Math.abs(target - value) < 0.001f) value = target;
        return value;
    }

    public float get() {
        return value;
    }

    public void set(float value) {
        this.value = value;
    }

    public static float clamp01(float t) {
        return Math.clamp(t, 0, 1);
    }

    public static float easeOutCubic(float t) {
        float inverse = 1 - clamp01(t);
        return 1 - inverse * inverse * inverse;
    }

    public static float easeInOutCubic(float t) {
        t = clamp01(t);
        return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
    }

    public static float easeOutBack(float t) {
        t = clamp01(t);
        float c1 = 1.70158f;
        float c3 = c1 + 1;
        float u = t - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    public static float easeInBack(float t) {
        t = clamp01(t);
        float c1 = 1.70158f;
        float c3 = c1 + 1;
        return c3 * t * t * t - c1 * t * t;
    }

    public static float easeOutElastic(float t) {
        t = clamp01(t);
        if (t == 0 || t == 1) return t;
        return (float) (Math.pow(2, -10 * t) * Math.sin((t * 10 - 0.75) * (2 * Math.PI / 3)) + 1);
    }

    public static float stagger(float progress, float delay, float length) {
        return clamp01((progress - delay) / length);
    }

    public static float lerp(float from, float to, float t) {
        return from + (to - from) * t;
    }
}
