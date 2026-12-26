package dev.features.music;

import javax.sound.sampled.AudioFormat;

public final class AudioMeter {
    public static final int BANDS = 4;
    private static final int HOP = 1024;
    private static final int RING = 64;
    private static final float[] CUTS = { 150, 800, 3200 };

    private final long[] ends = new long[RING];
    private final float[][] levels = new float[RING][BANDS];
    private final boolean[] kicks = new boolean[RING];
    private volatile int written;

    private boolean pcm16, bigEndian;
    private int channels;
    private float sampleRate = 44100;
    private final float[] coef = new float[CUTS.length];
    private final float[] low = new float[CUTS.length];
    private final double[] sums = new double[BANDS];
    private final float[] peaks = new float[BANDS];
    private int count;
    private long frames;
    private float bassAverage;
    private long lastKick = Long.MIN_VALUE / 2;

    public void reset(AudioFormat format) {
        pcm16 = format.getEncoding() == AudioFormat.Encoding.PCM_SIGNED && format.getSampleSizeInBits() == 16;
        bigEndian = format.isBigEndian();
        channels = Math.max(1, format.getChannels());
        sampleRate = format.getSampleRate() > 0 ? format.getSampleRate() : 44100;
        for (int i = 0; i < CUTS.length; i++) coef[i] = (float) (1 - Math.exp(-2 * Math.PI * CUTS[i] / sampleRate));
        java.util.Arrays.fill(low, 0);
        java.util.Arrays.fill(sums, 0);
        java.util.Arrays.fill(peaks, 0.02f);
        count = 0;
        frames = 0;
        bassAverage = 0;
        lastKick = Long.MIN_VALUE / 2;
        written = 0;
    }

    public void feed(byte[] buffer, int length) {
        if (!pcm16) return;
        int frameSize = channels * 2;
        for (int offset = 0; offset + frameSize <= length; offset += frameSize) {
            float mono = 0;
            for (int c = 0; c < channels; c++) {
                int p = offset + c * 2;
                int sample = bigEndian ? (buffer[p] << 8) | (buffer[p + 1] & 0xFF) : (buffer[p + 1] << 8) | (buffer[p] & 0xFF);
                mono += sample;
            }
            mono /= channels * 32768f;
            float previous = 0;
            for (int i = 0; i < CUTS.length; i++) {
                low[i] += coef[i] * (mono - low[i]);
                float band = low[i] - previous;
                sums[i] += band * band;
                previous = low[i];
            }
            float high = mono - previous;
            sums[BANDS - 1] += high * high;
            frames++;
            if (++count == HOP) push();
        }
    }

    private void push() {
        int slot = written % RING;
        float[] out = levels[slot];
        for (int i = 0; i < BANDS; i++) {
            float rms = (float) Math.sqrt(sums[i] / count);
            peaks[i] = Math.max(rms, Math.max(peaks[i] * 0.997f, 0.004f));
            out[i] = (float) Math.pow(Math.min(1, rms / peaks[i]), 1.4);
            sums[i] = 0;
        }
        float bass = (float) (out[0] * out[0]);
        boolean kick = bass > bassAverage * 1.45f + 0.04f && frames - lastKick > sampleRate * 0.22f;
        if (kick) lastKick = frames;
        bassAverage += (bass - bassAverage) * 0.06f;
        kicks[slot] = kick;
        ends[slot] = frames;
        count = 0;
        written++;
    }

    public float read(long playedFrame, float[] out) {
        int top = written;
        int from = Math.max(0, top - RING + 4);
        int found = -1;
        for (int n = top - 1; n >= from; n--) {
            if (ends[n % RING] <= playedFrame + HOP) {
                found = n;
                break;
            }
        }
        if (found < 0) {
            java.util.Arrays.fill(out, 0);
            return 0;
        }
        System.arraycopy(levels[found % RING], 0, out, 0, BANDS);
        for (int n = found; n >= Math.max(from, found - 16); n--) {
            if (kicks[n % RING]) {
                float age = Math.max(0, playedFrame - ends[n % RING]) / sampleRate;
                return (float) Math.exp(-age / 0.09f);
            }
        }
        return 0;
    }
}
