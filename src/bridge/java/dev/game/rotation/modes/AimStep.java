package dev.game.rotation.modes;

import dev.game.rotation.Rotation;

public record AimStep(Rotation rotation, float yawSpeed, float pitchSpeed, boolean dynamicReturn,
                          float yawReturnMin, float yawReturn, float pitchReturnMin, float pitchReturn) {

    public static AimStep fixedReturn(Rotation rotation, float yawSpeed, float pitchSpeed, float yawReturn, float pitchReturn) {
        return new AimStep(rotation, yawSpeed, pitchSpeed, false, yawReturn, yawReturn, pitchReturn, pitchReturn);
    }

    public static AimStep dynamicReturn(Rotation rotation, float yawSpeed, float pitchSpeed,
                                            float yawReturnMin, float yawReturn, float pitchReturnMin, float pitchReturn) {
        return new AimStep(rotation, yawSpeed, pitchSpeed, true, yawReturnMin, yawReturn, pitchReturnMin, pitchReturn);
    }
}
