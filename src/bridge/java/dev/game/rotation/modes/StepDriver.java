package dev.game.rotation.modes;

import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import net.minecraft.util.Mth;

import java.util.function.BooleanSupplier;

public final class StepDriver {

    private StepDriver() {
    }

    public static RotationDriver aim(AimStep aim, BooleanSupplier fresh) {
        return ctx -> {
            if (!fresh.getAsBoolean()) return ctx.current();
            return step(ctx.current(), ctx.target(), aim.yawSpeed(), aim.pitchSpeed());
        };
    }

    public static RotationDriver back(AimStep aim) {
        return ctx -> {
            Rotation current = ctx.current();
            Rotation target = ctx.target();
            float yawDelta = Mth.wrapDegrees(target.yaw() - current.yaw());
            float pitchDelta = target.pitch() - current.pitch();
            float yawSpeed = aim.yawReturn();
            float pitchSpeed = aim.pitchReturn();
            if (aim.dynamicReturn()) {
                yawSpeed = dynamicReturnSpeed(yawDelta, aim.yawReturnMin(), aim.yawReturn(), 90.0F);
                pitchSpeed = dynamicReturnSpeed(pitchDelta, aim.pitchReturnMin(), aim.pitchReturn(), 45.0F);
            }
            return step(current, target, yawSpeed, pitchSpeed);
        };
    }

    static float dynamicReturnSpeed(float delta, float minSpeed, float maxSpeed, float maxAngle) {
        float min = Math.min(minSpeed, maxSpeed);
        float max = Math.max(minSpeed, maxSpeed);
        if (min == max) return min;
        float factor = Mth.clamp(Math.abs(delta) / maxAngle, 0.0F, 1.0F);
        return Math.max(1.0F, Mth.lerp(factor, min, max));
    }

    private static Rotation step(Rotation current, Rotation target, float yawSpeed, float pitchSpeed) {
        float pitchDelta = target.pitch() - current.pitch();
        float yawDelta = Mth.wrapDegrees(target.yaw() - current.yaw());

        float clampedYaw = Math.min(Math.abs(yawDelta), yawSpeed);
        float clampedPitch = Math.min(Math.abs(pitchDelta), pitchSpeed);

        float stepYaw = Mth.clamp(yawDelta, -clampedYaw, clampedYaw);
        float stepPitch = Mth.clamp(pitchDelta, -clampedPitch, clampedPitch);

        float newYaw = current.yaw() + AimMath.getSensitivity(stepYaw);
        float newPitch = Mth.clamp(current.pitch() + AimMath.getSensitivity(stepPitch), -90F, 90F);
        return new Rotation(newYaw, newPitch);
    }
}
