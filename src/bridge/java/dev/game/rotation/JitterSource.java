package dev.game.rotation;

@FunctionalInterface
public interface JitterSource {

    float[] sample();

    JitterSource NONE = () -> new float[]{0, 0};

    static JitterSource random(float yaw, float pitch) {
        float y = Math.abs(yaw);
        float p = Math.abs(pitch);
        return () -> new float[]{
                (float) ((Math.random() * 2 - 1) * y),
                (float) ((Math.random() * 2 - 1) * p)
        };
    }
}
