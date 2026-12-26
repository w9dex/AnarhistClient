package dev.game.rotation;

import net.minecraft.util.Mth;

public final class CustomRotationDriver implements RotationDriver {
    private static final float RESTART_DEGREES = 20;

    private Rotation from;
    private int fromTick;
    private Rotation lastTarget;
    private boolean wasReturning;
    private boolean turnDone;
    private final float seed = (float) (Math.random() * 1000);

    @Override
    public Rotation next(RotationContext ctx) {
        RotationProfile profile = RotationProfile.get();
        boolean restart = from == null || ctx.tick() < fromTick || ctx.returning() != wasReturning || ctx.tick() == 0;
        if (!restart && turnDone && ctx.current().distanceTo(ctx.target()) > RESTART_DEGREES) restart = true;
        if (restart) {
            from = ctx.current();
            fromTick = ctx.tick();
            turnDone = false;
        }
        lastTarget = ctx.target();
        wasReturning = ctx.returning();

        float angle = from.distanceTo(ctx.target());
        float byAngle = Mth.clamp(angle / 90f, 0.15f, 2f);
        float duration = Math.clamp(profile.duration * (1 - profile.distanceScale + profile.distanceScale * byAngle), 50, 600);
        float t = (ctx.tick() - fromTick) * 50f / duration;

        Rotation aim;
        if (t < 1) {
            float progress = profile.evaluate(t);
            aim = new Rotation(from.yaw() + from.deltaYaw(ctx.target()) * progress, from.pitch() + from.deltaPitch(ctx.target()) * progress);
        } else {
            turnDone = true;
            float share = Mth.clamp(profile.tracking, 0.02f, 1);
            aim = ctx.current().lerp(ctx.target(), share, share);
        }

        float moving = Math.abs(ctx.velocity().yaw()) + Math.abs(ctx.velocity().pitch());
        float amount = profile.jitterStatic + profile.jitterDynamic * moving;
        if (amount > 0.001f) {
            float time = ctx.tick() * 0.35f + seed;
            float yawNoise = (float) (Math.sin(time * 1.7) * 0.6 + Math.sin(time * 3.9 + 1.3) * 0.3 + Math.sin(time * 7.3 + 2.1) * 0.1);
            float pitchNoise = (float) (Math.sin(time * 2.3 + 0.7) * 0.6 + Math.sin(time * 4.7 + 2.9) * 0.3 + Math.sin(time * 8.1) * 0.1);
            aim = new Rotation(aim.yaw() + yawNoise * amount, Mth.clamp(aim.pitch() + pitchNoise * amount * 0.7f, -90, 90));
        }
        return new Rotation(aim.yaw(), Mth.clamp(aim.pitch(), -90, 90));
    }
}
