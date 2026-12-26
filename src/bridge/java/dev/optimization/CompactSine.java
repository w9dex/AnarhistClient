package dev.optimization;

public final class CompactSine {
    private static final int FULL = 65536;
    private static final int QUARTER = FULL / 4;
    private static final int MASK = FULL - 1;
    private static final double TO_INDEX = 10430.378350470453;
    private static final int HALF = FULL / 2;
    private static final float[] QUARTER_WAVE = new float[QUARTER + 1];
    private static final float AT_HALF = (float) Math.sin(HALF / TO_INDEX);
    public static final boolean EXACT;

    static {
        for (int i = 0; i <= QUARTER; i++) QUARTER_WAVE[i] = (float) Math.sin(i / TO_INDEX);
        boolean exact = true;
        for (int i = 0; i < FULL && exact; i++) exact = Float.floatToRawIntBits(lookup(i)) == Float.floatToRawIntBits((float) Math.sin(i / TO_INDEX));
        EXACT = exact;
    }

    private CompactSine() {
    }

    public static float sin(double angle) {
        return lookup((int) ((long) (angle * TO_INDEX) & MASK));
    }

    public static float cos(double angle) {
        return lookup((int) ((long) (angle * TO_INDEX + QUARTER) & MASK));
    }

    private static float lookup(int index) {
        if (index == HALF) return AT_HALF;
        int step = index & (QUARTER - 1);
        return switch (index >>> 14) {
            case 0 -> QUARTER_WAVE[step];
            case 1 -> QUARTER_WAVE[QUARTER - step];
            case 2 -> -QUARTER_WAVE[step];
            default -> -QUARTER_WAVE[QUARTER - step];
        };
    }
}
