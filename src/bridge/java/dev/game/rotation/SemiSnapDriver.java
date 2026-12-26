package dev.game.rotation;

import java.util.concurrent.ThreadLocalRandom;

public final class SemiSnapDriver implements RotationDriver {
    private Rotation tripStart = Rotation.ZERO;
    private int tripTick;
    private int duration = 1;
    private boolean towardTarget;
    private int lastTick = -1;
    private boolean lastReturning;
    private boolean flipped;
    private boolean pendingToward;
    private int arrivedTicks;

    public void flip(boolean toTarget) {
        flipped = true;
        pendingToward = toTarget;
        arrivedTicks = 0;
    }

    public boolean settledOnTarget() {
        return towardTarget && !lastReturning && arrivedTicks >= 2;
    }

    private void begin(RotationContext ctx, boolean toTarget) {
        tripStart = ctx.current();
        tripTick = 0;
        towardTarget = toTarget && !ctx.returning();
        arrivedTicks = 0;
        float distance = tripStart.distanceTo(ctx.target());
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (towardTarget) {
            duration = distance < 45 ? 1 : 2;
        } else {
            duration = (distance < 30 ? 2 : 3) + (r.nextFloat() < 0.3f ? 1 : 0);
        }
    }

    private static float easeOutCubic(float t) {
        float u = 1 - t;
        return 1 - u * u * u;
    }

    private static float easeInOut(float t) {
        return t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
    }

    @Override
    public Rotation next(RotationContext ctx) {
        boolean newProcessTrip = ctx.tick() == 0 || ctx.tick() < lastTick || ctx.returning() != lastReturning;
        if (flipped || newProcessTrip) {
            begin(ctx, flipped ? pendingToward : towardTarget);
            flipped = false;
        } else {
            tripTick++;
        }
        lastTick = ctx.tick();
        lastReturning = ctx.returning();

        Rotation target = ctx.target();
        float t = Math.min(1f, (tripTick + 1) / (float) duration);
        if (t >= 1) {
            arrivedTicks++;
            Rotation current = ctx.current();
            return new Rotation(current.yaw() + current.deltaYaw(target), target.pitch());
        }
        float eased = towardTarget ? easeOutCubic(t) : easeInOut(t);
        float yaw = tripStart.yaw() + tripStart.deltaYaw(target) * eased;
        float pitch = tripStart.pitch() + (target.pitch() - tripStart.pitch()) * eased;
        return new Rotation(yaw, pitch);
    }
}
