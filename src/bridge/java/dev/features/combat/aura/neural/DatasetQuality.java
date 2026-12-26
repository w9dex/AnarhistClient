package dev.features.combat.aura.neural;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

public final class DatasetQuality {

    private static final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();

    public static final float MAX_DIST = 7.0F;
    public static final float MAX_DELTA = 150.0F;

    private static long lastTickNanos;
    private static double lastX, lastY, lastZ;
    private static boolean hasPos;

    private DatasetQuality() {
    }

    public static void reset() {
        lastTickNanos = 0;
        hasPos = false;
    }

    private static NeuralStats.Reject reject(NeuralStats.Reject r) {
        if (r != NeuralStats.Reject.NO_TARGET && r != NeuralStats.Reject.GUI
                && r != NeuralStats.Reject.STATE && r != NeuralStats.Reject.FAR) {
            NeuralStats.rejected.incrementAndGet();
        }
        NeuralStats.rejectByReason[r.ordinal()].incrementAndGet();
        return r;
    }

    public static NeuralStats.Reject checkState(LivingEntity target) {
        long now = System.nanoTime();
        double dtMs = lastTickNanos == 0 ? 50.0 : (now - lastTickNanos) / 1_000_000.0;
        lastTickNanos = now;

        if (mc.player == null || mc.level == null) return reject(NeuralStats.Reject.STATE);

        boolean teleport = false;
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        if (hasPos) {
            double d = Math.sqrt((x - lastX) * (x - lastX) + (y - lastY) * (y - lastY) + (z - lastZ) * (z - lastZ));
            teleport = d > 3.0;
        }
        lastX = x;
        lastY = y;
        lastZ = z;
        hasPos = true;

        if (mc.gui.screen() != null) return reject(NeuralStats.Reject.GUI);
        if (!mc.player.isAlive() || mc.player.isFallFlying() || mc.player.isPassenger()) {
            return reject(NeuralStats.Reject.STATE);
        }
        if (mc.player.isSpectator() || NeuralMc.rotating() || NeuralMc.freeLook()) {
            return reject(NeuralStats.Reject.ROTATION_OWNED);
        }
        if (teleport) return reject(NeuralStats.Reject.TELEPORT);
        if (dtMs < 20.0 || dtMs > 90.0) return reject(NeuralStats.Reject.LAG);
        if (target == null) return reject(NeuralStats.Reject.NO_TARGET);
        if (!target.isAlive() || target.isInvulnerable()) return reject(NeuralStats.Reject.INVALID);
        if (mc.player.distanceTo(target) > MAX_DIST) return reject(NeuralStats.Reject.FAR);
        return null;
    }

    public static NeuralStats.Reject checkLabel(float yawDelta, float pitchDelta, float pitchNow, float[] out) {
        if (Float.isNaN(yawDelta) || Float.isNaN(pitchDelta) || Float.isInfinite(yawDelta) || Float.isInfinite(pitchDelta)) {
            return reject(NeuralStats.Reject.INVALID);
        }
        float wrapped = Mth.wrapDegrees(yawDelta);
        if (Math.abs(wrapped - yawDelta) > 1e-3F) NeuralStats.corrected.incrementAndGet();
        yawDelta = wrapped;

        if (Math.abs(yawDelta) > MAX_DELTA || Math.abs(pitchDelta) > MAX_DELTA) {
            return reject(NeuralStats.Reject.HUGE_DELTA);
        }

        float step = gridStep();
        if (step > 1e-4F && Math.abs(pitchNow) < 89.5F) {
            if (!onGrid(yawDelta, step) || !onGrid(pitchDelta, step)) {
                return reject(NeuralStats.Reject.OFF_GRID);
            }
        }
        out[0] = yawDelta;
        out[1] = pitchDelta;
        NeuralStats.accepted.incrementAndGet();
        return null;
    }

    private static float gridStep() {
        float sens = mc.options.sensitivity().get().floatValue();
        float f = sens * 0.6F + 0.2F;
        return f * f * f * 8.0F * 0.15F;
    }

    private static boolean onGrid(float delta, float step) {
        float q = delta / step;
        return Math.abs(q - Math.round(q)) <= 0.12F;
    }
}
