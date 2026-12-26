package dev.features.combat.aura.neural;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class NeuralStats {

    public enum RecState {
        OFF("Idle"), RECORDING("Recording"), PAUSED("Paused");

        public final String title;

        RecState(String title) {
            this.title = title;
        }
    }

    public enum Phase {
        IDLE("Idle"), LOADING("Loading"), CLEANING("Cleaning"), CROSS_CHECK("Cross-check"),
        TRAINING("Training"), EXPORTING("Exporting"), DONE("Done"), FAILED("Failed");

        public final String title;

        Phase(String title) {
            this.title = title;
        }
    }

    public enum Reject {
        GUI, NO_TARGET, FAR, LAG, TELEPORT, INVALID, HUGE_DELTA, OFF_GRID, ROTATION_OWNED, STATE
    }

    public static volatile RecState recState = RecState.OFF;
    public static final AtomicLong accepted = new AtomicLong();
    public static final AtomicLong rejected = new AtomicLong();
    public static final AtomicLong corrected = new AtomicLong();
    public static final AtomicLong bytesWritten = new AtomicLong();
    public static final AtomicInteger[] rejectByReason = new AtomicInteger[Reject.values().length];
    public static volatile long recStartMillis;

    public static volatile Phase phase = Phase.IDLE;
    public static volatile String phaseDetail = "";
    public static volatile String device = "";
    public static volatile int epoch, totalEpochs;
    public static volatile float trainLoss, valLoss;
    public static volatile long etaSeconds;
    public static volatile int datasetSamples, datasetDropped;

    static {
        for (int i = 0; i < rejectByReason.length; i++) rejectByReason[i] = new AtomicInteger();
    }

    private NeuralStats() {
    }

    public static void resetRecorder() {
        accepted.set(0);
        rejected.set(0);
        corrected.set(0);
        bytesWritten.set(0);
        for (AtomicInteger a : rejectByReason) a.set(0);
        recStartMillis = System.currentTimeMillis();
    }

    public static float acceptRatio() {
        long a = accepted.get(), r = rejected.get();
        long total = a + r;
        return total == 0 ? 1F : (float) a / total;
    }

    public static boolean trainingActive() {
        Phase p = phase;
        return p == Phase.LOADING || p == Phase.CLEANING || p == Phase.CROSS_CHECK
                || p == Phase.TRAINING || p == Phase.EXPORTING;
    }
}
