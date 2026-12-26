package dev.game.net;

public final class NetStats {
    public enum Link {
        STABLE("Stable", 0xFF7CF5B0),
        JITTER("Jitter", 0xFFFFD36B),
        CONGESTED("Buffering", 0xFFFF9D4D),
        SPIKE("Spike", 0xFFFF4D6A),
        LOSS("Loss", 0xFFFF3B8D);

        public final String label;
        public final int color;

        Link(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    public static final int HISTORY = 140;

    public static Link link;
    public static float latency;
    public static int realPing;
    public static int outQueue;
    public static int inQueue;
    public static float lossPercent;
    public static final float[] history = new float[HISTORY];
    public static final Link[] historyLink = new Link[HISTORY];
    public static boolean showLag;
    public static boolean showBacktrack;

    public static boolean backtrack;
    public static int btHeld;
    public static float btAge;
    public static float btMax;
    public static float btGain;
    public static String btTarget = "";

    private NetStats() {
    }

    public static void push(float value, Link state) {
        System.arraycopy(history, 1, history, 0, HISTORY - 1);
        System.arraycopy(historyLink, 1, historyLink, 0, HISTORY - 1);
        history[HISTORY - 1] = value;
        historyLink[HISTORY - 1] = state;
    }

    public static void clearHistory() {
        java.util.Arrays.fill(history, 0);
        java.util.Arrays.fill(historyLink, null);
    }

    public static boolean shown() {
        return link != null && showLag || backtrack && showBacktrack;
    }
}
