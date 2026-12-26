package dev.features.combat.aura.neural;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class DatasetCleaner {

    public static final class Result {
        public NeuralDataset data;
        public final Map<String, Integer> dropped = new LinkedHashMap<>();
        public int corrected;
        public int input;
    }

    private static final int S = NeuralFeatures.SIZE;
    private static final int L = NeuralDataset.LABELS;
    private static final int HIST0_YAW = NeuralFeatures.F_HIST_START;
    private static final int HIST0_PITCH = NeuralFeatures.F_HIST_START + 1;

    private DatasetCleaner() {
    }

    private static void count(Result r, String key, int n) {
        if (n > 0) r.dropped.merge(key, n, Integer::sum);
    }

    public static Result clean(NeuralDataset in) {
        Result res = new Result();
        res.input = in.n;
        int n = in.n;
        boolean[] keep = new boolean[n];
        Arrays.fill(keep, true);

        NeuralDataset work = in;
        float[] y = in.y;

        int bad = 0;
        for (int i = 0; i < n; i++) {
            boolean ok = true;
            for (int k = 0; k < S && ok; k++) {
                float v = in.x[i * S + k];
                if (Float.isNaN(v) || Float.isInfinite(v)) ok = false;
            }
            for (int k = 0; k < L && ok; k++) {
                float v = y[i * L + k];
                if (Float.isNaN(v) || Float.isInfinite(v)) ok = false;
            }
            if (!ok) {
                keep[i] = false;
                bad++;
            }
        }
        count(res, "NaN/Inf", bad);

        float[] med = new float[S];
        float[] mad = new float[S];
        float[] col = new float[Math.max(n, 1)];
        for (int k = 0; k < S; k++) {
            int c = 0;
            for (int i = 0; i < n; i++) if (keep[i]) col[c++] = in.x[i * S + k];
            if (c == 0) continue;
            med[k] = median(col, c);
            float[] dev = new float[c];
            for (int i = 0; i < c; i++) dev[i] = Math.abs(col[i] - med[k]);
            mad[k] = median(dev, c) * 1.4826F;
        }
        int outliers = 0;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            int extreme = 0;
            for (int k = 0; k < S; k++) {
                if (mad[k] < 1e-4F) continue;
                if (Math.abs(in.x[i * S + k] - med[k]) / mad[k] > 14F) extreme++;
            }
            if (extreme >= 4) {
                keep[i] = false;
                outliers++;
            }
        }
        count(res, "outlier features", outliers);

        float[] ymed = new float[L];
        float[] ymad = new float[L];
        for (int k = 0; k < L; k++) {
            int c = 0;
            for (int i = 0; i < n; i++) if (keep[i]) col[c++] = y[i * L + k];
            if (c == 0) continue;
            ymed[k] = median(col, c);
            float[] dev = new float[c];
            for (int i = 0; i < c; i++) dev[i] = Math.abs(col[i] - ymed[k]);
            ymad[k] = median(dev, c) * 1.4826F;
        }
        int labelOut = 0;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            for (int k = 0; k < L; k++) {
                float d = Math.abs(y[i * L + k] - ymed[k]);
                if (d > 60F && d > 25F * Math.max(ymad[k], 0.05F)) {
                    keep[i] = false;
                    labelOut++;
                    break;
                }
            }
        }
        count(res, "outlier labels", labelOut);

        int dup = 0;
        int run = 0;
        for (int i = 1; i < n; i++) {
            if (!keep[i] || !keep[i - 1]) {
                run = 0;
                continue;
            }
            if (sameVector(in.x, i, i - 1)) {
                run++;
                if (run >= 4) {
                    keep[i] = false;
                    dup++;
                }
            } else {
                run = 0;
            }
        }
        count(res, "frozen/duplicate", dup);

        int idle = 0;
        int zeros = 0;
        for (int i = 0; i <= n; i++) {
            boolean zero = i < n && keep[i] && y[i * L] == 0F && y[i * L + 1] == 0F
                    && (Math.abs(in.x[i * S + NeuralFeatures.F_ERR_YAW]) > 15F / 180F
                    || Math.abs(in.x[i * S + NeuralFeatures.F_ERR_PITCH]) > 15F / 90F);
            if (zero) {
                zeros++;
            } else {
                if (zeros >= 30) {
                    for (int j = i - zeros; j < i; j++) {
                        keep[j] = false;
                        idle++;
                    }
                }
                zeros = 0;
            }
        }
        count(res, "not tracking", idle);

        int inconsistent = 0;
        for (int i = 0; i + 1 < n; i++) {
            if (!keep[i] || !keep[i + 1] || in.cont[i + 1] != 1) continue;
            float hy = in.x[(i + 1) * S + HIST0_YAW] * 30F;
            float hp = in.x[(i + 1) * S + HIST0_PITCH] * 30F;
            if (Math.abs(hy - y[i * L]) > 0.6F || Math.abs(hp - y[i * L + 1]) > 0.6F) {
                keep[i] = false;
                inconsistent++;
            }
        }
        count(res, "label/history mismatch", inconsistent);

        float[] labels = y.clone();
        int fixed = 0;
        final int w = 3;
        float[] win = new float[2 * w + 1];
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            for (int k = 0; k < L; k++) {
                int c = 0;
                for (int j = Math.max(0, i - w); j <= Math.min(n - 1, i + w); j++) {
                    if (!keep[j]) continue;
                    if (j != i && !sameRun(in, i, j)) continue;
                    win[c++] = y[j * L + k];
                }
                if (c < 5) continue;
                float m = median(win, c);
                float[] dev = new float[c];
                for (int q = 0; q < c; q++) dev[q] = Math.abs(win[q] - m);
                float madW = median(dev, c) * 1.4826F;
                float d = Math.abs(y[i * L + k] - m);
                if (d > 40F && d > 8F * Math.max(madW, 0.25F)) {
                    labels[i * L + k] = m;
                    fixed++;
                }
            }
        }
        res.corrected = fixed;

        res.data = work.filter(keep);
        int idx = 0;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            res.data.y[idx * L] = labels[i * L];
            res.data.y[idx * L + 1] = labels[i * L + 1];
            idx++;
        }
        dropAnomalousSessions(res);
        return res;
    }

    private static boolean sameRun(NeuralDataset d, int a, int b) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        for (int i = lo + 1; i <= hi; i++) if (d.cont[i] != 1) return false;
        return true;
    }

    private static boolean sameVector(float[] x, int a, int b) {
        int oa = a * S, ob = b * S;
        for (int k = 0; k < S; k++) if (x[oa + k] != x[ob + k]) return false;
        return true;
    }

    private static void dropAnomalousSessions(Result res) {
        NeuralDataset d = res.data;
        int sessions = 0;
        for (int i = 0; i < d.n; i++) sessions = Math.max(sessions, d.session[i] + 1);
        if (sessions < 3) return;
        double[] sum = new double[sessions];
        int[] cnt = new int[sessions];
        for (int i = 0; i < d.n; i++) {
            sum[d.session[i]] += Math.hypot(d.y[i * L], d.y[i * L + 1]);
            cnt[d.session[i]]++;
        }
        float[] means = new float[sessions];
        int c = 0;
        for (int s = 0; s < sessions; s++) if (cnt[s] > 0) means[c++] = (float) (sum[s] / cnt[s]);
        float m = median(means, c);
        boolean[] keep = new boolean[d.n];
        int dropped = 0;
        for (int i = 0; i < d.n; i++) {
            int s = d.session[i];
            float mean = (float) (sum[s] / cnt[s]);
            boolean anomaly = mean > 5F * Math.max(m, 0.2F);
            keep[i] = !anomaly;
            if (anomaly) dropped++;
        }
        if (dropped > 0) {
            count(res, "anomalous session", dropped);
            res.data = d.filter(keep);
        }
    }

    static float median(float[] a, int c) {
        if (c == 0) return 0F;
        float[] t = Arrays.copyOf(a, c);
        Arrays.sort(t);
        return (c & 1) == 1 ? t[c / 2] : 0.5F * (t[c / 2 - 1] + t[c / 2]);
    }
}
