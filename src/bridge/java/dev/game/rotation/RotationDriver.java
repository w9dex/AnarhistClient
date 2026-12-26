package dev.game.rotation;

import net.minecraft.util.Mth;

import java.util.function.Supplier;

@FunctionalInterface
public interface RotationDriver {

    Rotation next(RotationContext context);

    RotationDriver STEP = ctx -> ctx.current().stepToward(ctx.target(), ctx.yawSpeed(), ctx.pitchSpeed());

    RotationDriver INSTANT = ctx -> ctx.target();

    RotationDriver HOLD = RotationContext::target;

    static RotationDriver lerp(float factor) {
        float f = Mth.clamp(factor, 0.0f, 1.0f);
        return ctx -> ctx.current().lerp(ctx.target(), f, f);
    }

    static RotationDriver dynamicReturn(float speed) {
        float s = Mth.clamp(speed, 0.01f, 1.0f);
        return ctx -> {
            float f = Math.min(1.0f, s * (1.0f + ctx.distance() / 30.0f));
            return ctx.current().lerp(ctx.target(), f, f);
        };
    }

    static RotationDriver external(Supplier<Rotation> source) {
        return ctx -> {
            Rotation given = source.get();
            return given != null ? given : ctx.current();
        };
    }

    static RotationDriver curved(java.util.function.DoubleUnaryOperator curve) {
        return ctx -> {
            float cap = (float) curve.applyAsDouble(ctx.distance());
            return ctx.current().stepToward(ctx.target(), cap, cap);
        };
    }

    static RotationDriver smooth(float maxYaw, float maxPitch, float acceleration, float gain) {
        return ctx -> {
            float deltaYaw = ctx.deltaYaw();
            float deltaPitch = ctx.deltaPitch();
            float wantYaw = Mth.clamp(deltaYaw * gain, -maxYaw, maxYaw);
            float wantPitch = Mth.clamp(deltaPitch * gain, -maxPitch, maxPitch);

            Rotation velocity = ctx.velocity();
            float yaw = velocity.yaw() + Mth.clamp(wantYaw - velocity.yaw(), -acceleration, acceleration);
            float pitch = velocity.pitch() + Mth.clamp(wantPitch - velocity.pitch(), -acceleration * 0.8f, acceleration * 0.8f);

            if (Math.signum(yaw) == Math.signum(deltaYaw) && Math.abs(yaw) > Math.abs(deltaYaw)) yaw = deltaYaw;
            if (Math.signum(pitch) == Math.signum(deltaPitch) && Math.abs(pitch) > Math.abs(deltaPitch)) pitch = deltaPitch;
            if (Math.abs(deltaYaw) < 0.05f && Math.abs(yaw) < acceleration) yaw = deltaYaw;
            if (Math.abs(deltaPitch) < 0.05f && Math.abs(pitch) < acceleration) pitch = deltaPitch;

            Rotation current = ctx.current();
            return new Rotation(current.yaw() + yaw, Mth.clamp(current.pitch() + pitch, -90, 90));
        };
    }
}
