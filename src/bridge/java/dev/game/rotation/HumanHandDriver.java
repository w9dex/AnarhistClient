package dev.game.rotation;

import java.util.Random;

public final class HumanHandDriver implements RotationDriver {
    private static final int HISTORY = 8;
    private static final float TELEPORT_DEGREES = 30;
    private static final float ON_BOX_SHARE = 1f;
    private static final float RUSH_FROM_DEGREES = 1;
    private static final float RETURN_HALF_SIZE = 0.6f;
    private static final float RETURN_FINISH_DEGREES = 8;
    private static final float COUNT_CARRY = 0.7f;

    private static final float SECOND_REACTION_TICK_CHANCE = 0.159f;
    private static final float THIRD_REACTION_TICK_CHANCE = 0f;
    private static final float LAPSE_CHANCE = 0.072f;
    private static final int MIN_LAPSE_TICKS = 2;
    private static final int MAX_LAPSE_TICKS = 9;

    private static final float OWN_MOTION_GAIN = 0.9f;
    private static final float HIT_PURSUIT = 0.9f;
    private static final float HIT_PEAK_SPEED = 36;
    private static final float YAW_PURSUIT = 0.2f;
    private static final float PITCH_PURSUIT = 0.432f;
    private static final float YAW_SPEED_SMOOTHING = 1f;
    private static final float PITCH_SPEED_SMOOTHING = 0.595f;

    private static final float YAW_DEAD_ZONE = 0.729f;
    private static final float YAW_BASE_TICKS = 3f;
    private static final float YAW_FITTS_TICKS = 1.511f;
    private static final float YAW_TICKS_SPREAD = 0.6f;
    private static final int MAX_YAW_TICKS = 7;
    private static final float PEAK_SPEED = 42.6f;
    private static final float PEAK_SPEED_PER_AVERAGE = 1.875f;
    private static final int MAX_SLOWED_TICKS = 9;
    private static final float BIG_TURN_DEGREES = 60;
    private static final int BIG_TURN_TICKS = 3;
    private static final int BIG_TURN_EXTRA_TICKS = 2;
    private static final float BIG_TURN_GAIN = 0.95f;
    private static final float BIG_TURN_GAIN_SPREAD = 0.08f;
    private static final float YAW_GAIN = 0.891f;
    private static final float YAW_GAIN_SPREAD = 0.412f;
    private static final float MIN_YAW_GAIN = 0.3f;
    private static final float OVERSHOOT_CHANCE = 0.13f;
    private static final float OVERSHOOT_GAIN = 1.3f;
    private static final float OVERSHOOT_GAIN_SPREAD = 0.12f;
    private static final float LEAD = 0.761f;
    private static final float YAW_REST_PER_TICK = 0.582f;
    private static final float YAW_REST_TICKS = 1.407f;

    private static final float PITCH_DEAD_ZONE = 0.529f;
    private static final float PITCH_BASE_TICKS = 2.925f;
    private static final float PITCH_FITTS_TICKS = 1.149f;
    private static final float PITCH_TICKS_SPREAD = 0.7f;
    private static final int MAX_PITCH_TICKS = 9;
    private static final float PITCH_GAIN = 0.691f;
    private static final float PITCH_GAIN_SPREAD = 0.162f;
    private static final float MIN_PITCH_GAIN = 0.2f;
    private static final float PITCH_REST_PER_TICK = 1.0f;
    private static final float PITCH_REST_TICKS = 2.396f;

    private static final float TURN_CHANCE = 0.3f;
    private static final float TURN_FROM = 2.022f;
    private static final float ECHO_CHANCE = 0.3f;
    private static final float ECHO_SIZE = 0.1f;
    private static final float ECHO_FROM = 4.513f;
    private static final int MAX_YAW_STROKES = 2;

    private static final float YAW_TO_PITCH = 0.07f;
    private static final float YAW_TO_PITCH_SPREAD = 0.253f;
    private static final float YAW_TO_PITCH_FROM = 7.141f;

    private static final int MIN_STROKE_TICKS = 2;
    private static final float HIT_GAIN_SPREAD = 0.04f;
    private static final int HIT_REST_TICKS = 1;
    private static final float REST_SPREAD = 0.3f;
    private static final float AMPLITUDE_NOISE = 0.1f;
    private static final float YAW_SPEED_NOISE = 0.07f;
    private static final float PITCH_SPEED_NOISE = 0.07f;
    private static final float NOISE_SMOOTHING = 0.597f;
    private static final float TREMOR = 0f;
    private static final float IDLE_TARGET_SPEED = 8f;
    private static final float PITCH_PEAK_SPEED = 10;
    private static final int MAX_SLOWED_PITCH_TICKS = 12;
    private static final float PITCH_AIM = -0.117f;
    private static final float STILL_SPEED = 1.611f;
    private static final float STILL_CHANCE = 0.9f;
    private static final int MAX_STILL_TICKS = 2;

    private final Random random;
    private final float[] seenYaw = new float[HISTORY];
    private final float[] seenPitch = new float[HISTORY];
    private int seen;
    private float targetSpeedYaw, targetSpeedPitch;
    private final Strokes yawStrokes = new Strokes(4);
    private final Strokes pitchStrokes = new Strokes(3);
    private int yawRest, pitchRest, stillTicks, lapseTicks;
    private int reactionTicks;
    private float pursuit, deadZone;
    private float noiseYaw, noisePitch;
    private float carryYaw, carryPitch;
    private float halfYaw = 5, halfPitch = 15;
    private boolean hitDue;
    private float ownYaw, ownPitch;
    private float ownGain;
    private boolean lookOnBox;
    private int lastTick = -1;
    private boolean lastReturning;

    public HumanHandDriver() {
        this(new Random());
    }

    HumanHandDriver(Random random) {
        this.random = random;
        rollHand();
    }

    public void aimAt(float boxHalfYaw, float boxHalfPitch, boolean hitDue, boolean lookOnBox, float ownMotionYaw, float ownMotionPitch) {
        this.halfYaw = boxHalfYaw;
        this.halfPitch = boxHalfPitch;
        this.hitDue = hitDue;
        this.lookOnBox = lookOnBox;
        boolean teleported = Math.abs(ownMotionYaw) > TELEPORT_DEGREES || Math.abs(ownMotionPitch) > TELEPORT_DEGREES;
        this.ownYaw = teleported ? 0 : ownMotionYaw;
        this.ownPitch = teleported ? 0 : ownMotionPitch;
    }

    @Override
    public Rotation next(RotationContext ctx) {
        if (ctx.tick() == 0 || ctx.tick() < lastTick || ctx.returning() != lastReturning) forget();
        lastTick = ctx.tick();
        lastReturning = ctx.returning();
        if (ctx.returning()) {
            boolean lastStretch = ctx.distance() < RETURN_FINISH_DEGREES;
            return step(ctx.current(), ctx.target(), RETURN_HALF_SIZE, RETURN_HALF_SIZE, lastStretch, 0, 0, Rotation.gcdFactor());
        }
        return step(ctx.current(), ctx.target(), halfYaw, halfPitch, hitDue, lookOnBox, ownYaw, ownPitch, Rotation.gcdFactor());
    }

    private void forget() {
        seen = 0;
        targetSpeedYaw = targetSpeedPitch = 0;
        yawStrokes.clear();
        pitchStrokes.clear();
        yawRest = pitchRest = stillTicks = lapseTicks = 0;
        carryYaw = carryPitch = 0;
        rollHand();
    }

    private void rollHand() {
        reactionTicks = 1 + (random.nextFloat() < SECOND_REACTION_TICK_CHANCE ? 1 : 0) + (random.nextFloat() < THIRD_REACTION_TICK_CHANCE ? 1 : 0);
        pursuit = YAW_PURSUIT * (0.8f + 0.4f * random.nextFloat());
        deadZone = YAW_DEAD_ZONE * (0.6f + 0.8f * random.nextFloat());
        ownGain = OWN_MOTION_GAIN * (0.9f + 0.2f * random.nextFloat());
    }

    Rotation step(Rotation current, Rotation goal, float halfYaw, float halfPitch, boolean hitDue, float ownYaw, float ownPitch, double gcd) {
        return step(current, goal, halfYaw, halfPitch, hitDue, null, ownYaw, ownPitch, gcd);
    }

    private Rotation step(Rotation current, Rotation goal, float halfYaw, float halfPitch, boolean hitDue, Boolean lookOnBox,
                          float ownYaw, float ownPitch, double gcd) {
        for (int i = 0; i < seen; i++) {
            seenYaw[i] += ownYaw;
            seenPitch[i] += ownPitch;
        }
        see(goal);
        int delay = Math.min(hitDue ? 0 : reactionTicks, seen - 1);
        float goalYaw = seenAgo(seenYaw, delay), goalPitch = seenAgo(seenPitch, delay);
        float speedYaw = 0, speedPitch = 0;
        if (seen >= delay + 2) {
            speedYaw = goalYaw - seenAgo(seenYaw, delay + 1);
            speedPitch = goalPitch - seenAgo(seenPitch, delay + 1);
            if (Math.abs(speedYaw) > TELEPORT_DEGREES || Math.abs(speedPitch) > TELEPORT_DEGREES) speedYaw = speedPitch = 0;
        }
        targetSpeedYaw += (speedYaw - targetSpeedYaw) * YAW_SPEED_SMOOTHING;
        targetSpeedPitch += (speedPitch - targetSpeedPitch) * PITCH_SPEED_SMOOTHING;

        float followYaw = targetSpeedYaw * (hitDue ? HIT_PURSUIT : pursuit) + ownYaw * (hitDue ? 1 : ownGain);
        float followPitch = targetSpeedPitch * (hitDue ? HIT_PURSUIT : PITCH_PURSUIT) + ownPitch * (hitDue ? 1 : ownGain);
        float errorYaw = wrap(goalYaw - current.yaw()) - followYaw;
        float errorPitch = goalPitch + halfPitch * PITCH_AIM - current.pitch() - followPitch;
        float plannedYaw = yawStrokes.left();
        boolean strokeGoesAway = Math.abs(wrap(errorYaw - plannedYaw)) > Math.abs(errorYaw);
        if (strokeGoesAway && Math.abs(errorYaw) > halfYaw * TURN_FROM && lapseTicks == 0 && random.nextFloat() < TURN_CHANCE) {
            yawStrokes.clear();
            yawRest = 0;
            plannedYaw = 0;
        }
        float leftYaw = wrap(errorYaw - plannedYaw);
        float leftPitch = errorPitch - pitchStrokes.left();
        boolean yawOff = Math.abs(errorYaw) >= (lookOnBox == null ? halfYaw * ON_BOX_SHARE : RUSH_FROM_DEGREES);
        boolean pitchOff = Math.abs(errorPitch) >= (lookOnBox == null ? halfPitch * ON_BOX_SHARE : RUSH_FROM_DEGREES);
        boolean rushed = hitDue && (lookOnBox == null ? yawOff || pitchOff : !lookOnBox);

        if (yawRest > 0) yawRest--;
        if (pitchRest > 0) pitchRest--;
        boolean targetSlow = Math.hypot(targetSpeedYaw, targetSpeedPitch) < IDLE_TARGET_SPEED;
        boolean resting = targetSlow && Math.abs(leftYaw) < halfYaw && Math.abs(leftPitch) < halfPitch;
        boolean bigTurn = Math.abs(leftYaw) > BIG_TURN_DEGREES && yawStrokes.planned() == 0;
        if (bigTurn) lapseTicks = 0;
        if (attentive(hitDue)) {
            boolean yawNeeded = bigTurn || rushed && yawOff && yawStrokes.planned() == 0 && yawRest == 0
                    || yawRest == 0 && !resting && Math.abs(leftYaw) >= halfYaw * deadZone;
            if (yawNeeded && yawStrokes.planned() < MAX_YAW_STROKES) planYaw(leftYaw, halfYaw, hitDue);
            boolean pitchNeeded = rushed && pitchOff && !pitchStrokes.active() && pitchRest == 0 || pitchRest == 0 && !resting && Math.abs(leftPitch) >= halfPitch * PITCH_DEAD_ZONE;
            if (pitchNeeded && pitchStrokes.hasRoom()) planPitch(leftPitch, halfPitch, hitDue);
        }

        boolean stroking = yawStrokes.active() || pitchStrokes.active();
        float moveYaw = followYaw + yawStrokes.advance();
        float ended = yawStrokes.endedAmplitude();
        if (Math.abs(ended) > ECHO_FROM && random.nextFloat() < ECHO_CHANCE) {
            float share = Math.abs(ECHO_SIZE + (float) random.nextGaussian() * ECHO_SIZE * 0.5f);
            yawStrokes.addEcho(-ended * share, MIN_STROKE_TICKS + random.nextInt(2));
        }
        float movePitch = followPitch + pitchStrokes.advance();
        float speed = (float) Math.hypot(moveYaw, movePitch);
        noiseYaw += ((float) random.nextGaussian() - noiseYaw) * NOISE_SMOOTHING;
        noisePitch += ((float) random.nextGaussian() - noisePitch) * NOISE_SMOOTHING;
        moveYaw += noiseYaw * (TREMOR + Math.abs(moveYaw) * YAW_SPEED_NOISE);
        movePitch += noisePitch * (TREMOR * 0.6f + Math.abs(movePitch) * PITCH_SPEED_NOISE);

        if (!stroking && resting) {
            moveYaw = ownYaw * (hitDue ? 1 : ownGain);
            movePitch = ownPitch * (hitDue ? 1 : ownGain);
        } else if (stillTicks > 0 && !rushed) {
            stillTicks--;
            moveYaw = movePitch = 0;
        } else if (!rushed && speed < STILL_SPEED && !stroking && random.nextFloat() < STILL_CHANCE) {
            stillTicks = random.nextInt(MAX_STILL_TICKS + 1);
            moveYaw = movePitch = 0;
        }
        return onMouseGrid(current, moveYaw, movePitch, gcd);
    }

    private boolean attentive(boolean hitDue) {
        if (hitDue) {
            lapseTicks = 0;
        } else if (lapseTicks > 0) {
            lapseTicks--;
        } else if (random.nextFloat() < LAPSE_CHANCE) {
            lapseTicks = MIN_LAPSE_TICKS + random.nextInt(MAX_LAPSE_TICKS - MIN_LAPSE_TICKS + 1);
        }
        return lapseTicks == 0;
    }

    private void planYaw(float left, float halfYaw, boolean hitDue) {
        int ticks = strokeTicks(YAW_BASE_TICKS, YAW_FITTS_TICKS, YAW_TICKS_SPREAD, Math.abs(left) / Math.max(2f, halfYaw), MAX_YAW_TICKS, hitDue);
        float gain;
        if (hitDue) gain = 1 + (float) random.nextGaussian() * HIT_GAIN_SPREAD;
        else if (Math.abs(left) > BIG_TURN_DEGREES) gain = BIG_TURN_GAIN + (float) random.nextGaussian() * BIG_TURN_GAIN_SPREAD;
        else if (random.nextFloat() < OVERSHOOT_CHANCE) gain = OVERSHOOT_GAIN + (float) random.nextGaussian() * OVERSHOOT_GAIN_SPREAD;
        else gain = Math.max(MIN_YAW_GAIN, YAW_GAIN + (float) random.nextGaussian() * YAW_GAIN_SPREAD);
        float lead = hitDue ? 1 - HIT_PURSUIT : LEAD * (0.5f + random.nextFloat()) * (1 - pursuit);
        float peakSpeed = (hitDue ? HIT_PEAK_SPEED : PEAK_SPEED) * (0.75f + 0.5f * random.nextFloat());
        int fastest = (int) Math.ceil(PEAK_SPEED_PER_AVERAGE * Math.abs(left) / peakSpeed);
        ticks = hitDue ? Math.max(MIN_STROKE_TICKS, fastest) : Math.max(ticks, Math.min(MAX_SLOWED_TICKS, fastest));
        if (Math.abs(left) > BIG_TURN_DEGREES) ticks = BIG_TURN_TICKS + random.nextInt(BIG_TURN_EXTRA_TICKS + 1);
        float yaw = (left + targetSpeedYaw * ticks * lead) * gain;
        yaw += (float) random.nextGaussian() * (hitDue ? HIT_GAIN_SPREAD : AMPLITUDE_NOISE) * Math.abs(yaw);
        yawStrokes.add(yaw, ticks, strokeSkew());
        if (Math.abs(yaw) > YAW_TO_PITCH_FROM && pitchStrokes.hasRoom()) {
            pitchStrokes.add(yaw * (YAW_TO_PITCH + (float) random.nextGaussian() * YAW_TO_PITCH_SPREAD), ticks, strokeSkew());
        }
        yawRest = restAfter(ticks, YAW_REST_PER_TICK, YAW_REST_TICKS, hitDue);
        rollHand();
    }

    private void planPitch(float left, float halfPitch, boolean hitDue) {
        int ticks = strokeTicks(PITCH_BASE_TICKS, PITCH_FITTS_TICKS, PITCH_TICKS_SPREAD, Math.abs(left) / Math.max(2f, halfPitch * 0.5f), MAX_PITCH_TICKS, hitDue);
        float gain = hitDue ? 1 + (float) random.nextGaussian() * HIT_GAIN_SPREAD
                : Math.max(MIN_PITCH_GAIN, PITCH_GAIN + (float) random.nextGaussian() * PITCH_GAIN_SPREAD);
        if (hitDue) ticks = Math.max(MIN_STROKE_TICKS, (int) Math.ceil(PEAK_SPEED_PER_AVERAGE * Math.abs(left) / HIT_PEAK_SPEED));
        float pitch = (left + (hitDue ? targetSpeedPitch * ticks * (1 - HIT_PURSUIT) : 0)) * gain;
        if (!hitDue) ticks = Math.max(ticks, Math.min(MAX_SLOWED_PITCH_TICKS, (int) Math.ceil(PEAK_SPEED_PER_AVERAGE * Math.abs(pitch) / PITCH_PEAK_SPEED)));
        pitch += (float) random.nextGaussian() * (hitDue ? HIT_GAIN_SPREAD : AMPLITUDE_NOISE) * Math.abs(pitch);
        pitchStrokes.add(pitch, ticks, strokeSkew());
        pitchRest = restAfter(ticks, PITCH_REST_PER_TICK, PITCH_REST_TICKS, hitDue);
    }

    private int strokeTicks(float base, float fitts, float spread, float difficulty, int most, boolean hitDue) {
        float log = (float) (Math.log(1 + difficulty) / Math.log(2));
        int ticks = Math.round(base + fitts * log + (float) random.nextGaussian() * spread);
        return Math.clamp(ticks - (hitDue ? 1 : 0), MIN_STROKE_TICKS, most);
    }

    private int restAfter(int strokeTicks, float perTick, float base, boolean hitDue) {
        int rest = Math.max(0, Math.round(strokeTicks * perTick + base + (float) random.nextGaussian() * REST_SPREAD));
        return hitDue ? Math.min(rest, HIT_REST_TICKS) : rest;
    }

    private float strokeSkew() {
        return 0.7f + 0.6f * random.nextFloat();
    }

    private void see(Rotation goal) {
        float yaw = seen == 0 ? goal.yaw() : seenAgo(seenYaw, 0) + wrap(goal.yaw() - seenAgo(seenYaw, 0));
        if (seen == HISTORY) {
            System.arraycopy(seenYaw, 1, seenYaw, 0, HISTORY - 1);
            System.arraycopy(seenPitch, 1, seenPitch, 0, HISTORY - 1);
            seen--;
        }
        seenYaw[seen] = yaw;
        seenPitch[seen] = goal.pitch();
        seen++;
    }

    private float seenAgo(float[] values, int ticksAgo) {
        return values[seen - 1 - ticksAgo];
    }

    private Rotation onMouseGrid(Rotation current, float moveYaw, float movePitch, double gcd) {
        if (gcd < 1e-6) return new Rotation(current.yaw() + moveYaw, clampPitch(current.pitch() + movePitch));
        double wantYaw = moveYaw / gcd + carryYaw, wantPitch = movePitch / gcd + carryPitch;
        long countsYaw = Math.round(wantYaw), countsPitch = Math.round(wantPitch);
        carryYaw = (float) Math.clamp(wantYaw - countsYaw, -1, 1) * COUNT_CARRY;
        carryPitch = (float) Math.clamp(wantPitch - countsPitch, -1, 1) * COUNT_CARRY;
        return new Rotation(current.yaw() + (float) (countsYaw * gcd), clampPitch(current.pitch() + (float) (countsPitch * gcd)));
    }

    private static float clampPitch(float pitch) {
        return Math.clamp(pitch, -90f, 90f);
    }

    private static float wrap(float degrees) {
        float wrapped = degrees % 360;
        if (wrapped >= 180) wrapped -= 360;
        if (wrapped < -180) wrapped += 360;
        return wrapped;
    }

    private static final class Strokes {
        private final float[] amplitude, done, skew;
        private final int[] ticks, tick;
        private final boolean[] echo;
        private float ended;

        Strokes(int capacity) {
            amplitude = new float[capacity];
            done = new float[capacity];
            skew = new float[capacity];
            ticks = new int[capacity];
            tick = new int[capacity];
            echo = new boolean[capacity];
        }

        void clear() {
            java.util.Arrays.fill(ticks, 0);
        }

        boolean active() {
            for (int length : ticks) if (length > 0) return true;
            return false;
        }

        boolean hasRoom() {
            for (int length : ticks) if (length == 0) return true;
            return false;
        }

        int planned() {
            int planned = 0;
            for (int i = 0; i < ticks.length; i++) if (ticks[i] > 0 && !echo[i]) planned++;
            return planned;
        }

        float left() {
            float left = 0;
            for (int i = 0; i < ticks.length; i++) if (ticks[i] > 0) left += amplitude[i] * (1 - done[i]);
            return left;
        }

        float endedAmplitude() {
            return ended;
        }

        void add(float degrees, int length, float curveSkew) {
            put(degrees, length, curveSkew, false);
        }

        void addEcho(float degrees, int length) {
            put(degrees, length, 1, true);
        }

        private void put(float degrees, int length, float curveSkew, boolean isEcho) {
            for (int i = 0; i < ticks.length; i++) {
                if (ticks[i] > 0) continue;
                amplitude[i] = degrees;
                ticks[i] = length;
                tick[i] = 0;
                done[i] = 0;
                skew[i] = curveSkew;
                echo[i] = isEcho;
                return;
            }
        }

        float advance() {
            float moved = 0;
            ended = 0;
            for (int i = 0; i < ticks.length; i++) {
                if (ticks[i] == 0) continue;
                tick[i]++;
                float t = (float) Math.pow(Math.min(1f, tick[i] / (float) ticks[i]), skew[i]);
                float now = t * t * t * (10 - 15 * t + 6 * t * t);
                moved += amplitude[i] * (now - done[i]);
                done[i] = now;
                if (tick[i] < ticks[i]) continue;
                ticks[i] = 0;
                if (!echo[i] && Math.abs(amplitude[i]) > Math.abs(ended)) ended = amplitude[i];
            }
            return moved;
        }
    }
}
