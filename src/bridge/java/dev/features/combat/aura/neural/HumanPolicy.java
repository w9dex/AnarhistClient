package dev.features.combat.aura.neural;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

public final class HumanPolicy {

    private static final int K = 4;
    private static final int D = 11;
    private static final float[] W = {1F, 1F, 6F, 6F, 3F, 3F, 2F, 1.4F, 1F, 0.2F, 0.3F};
    private static final boolean[] YAW_DIM = {true, false, true, false, true, false, true, false, true, false, false};
    private static final boolean[] PITCH_DIM = {false, true, false, true, false, true, false, true, false, false, false};
    private static final int HORIZON = 4;
    private static final float MOTION_KEEP = 0.7F;
    private static final float TEMP = 0.15F;
    private static final int MIN_SEGMENT = 3;
    private static final int MIN_RECORDS = 800;
    private static final float WILD = 1.5F;
    private static final float HALF_CAP = 8F;

    public static volatile float accuracy = 0.8F;

    private static volatile HumanPolicy instance;
    private static volatile boolean building;
    private static volatile String status = "не построена";

    private final int n;
    private final float[] ctx;
    private final float[] errY, errP, stepY, stepP, motY;
    private final boolean[] next;
    private final int[] row;
    private final int[] fut;
    private final float[] futMotY;

    int exLo = -1, exHi = -1;

    private int cur = -1, segLen;
    private float signY = 1F, signP = 1F;
    private long ticks, switches;

    private final float[] bestD = new float[K];
    private final int[] bestI = new int[K];
    private final float[] q = new float[D];

    private HumanPolicy(int n, float[] ctx, float[][] a, boolean[] next, int[] row) {
        this.n = n;
        this.ctx = ctx;
        errY = a[0]; errP = a[1]; stepY = a[2]; stepP = a[3]; motY = a[4];
        this.next = next;
        this.row = row;
        fut = new int[n];
        futMotY = new float[n];
        for (int i = 0; i < n; i++) {
            int j = i;
            for (int h = 0; h < HORIZON && j < n - 1 && next[j]; h++) {
                j++;
                futMotY[i] += motY[j];
            }
            fut[i] = j;
        }
    }

    public synchronized void resetTrack() {
        cur = -1;
        segLen = 0;
    }

    public static String status() {
        HumanPolicy p = instance;
        if (p != null && p.switches > 0) {
            return status + String.format(java.util.Locale.ROOT, ", средний отрезок %.1f тика", p.ticks / (double) p.switches);
        }
        return status;
    }

    public int debugRow() {
        return cur < 0 ? -1 : row[cur];
    }

    public int debugSegLen() {
        return segLen;
    }

    public static HumanPolicy get() {
        HumanPolicy p = instance;
        if (p == null && !building) rebuildAsync();
        return p;
    }

    public static HumanPolicy peek() {
        return instance;
    }

    public static void rebuildAsync() {
        if (building) return;
        building = true;
        Thread t = new Thread(() -> {
            try {
                NeuralDataset ds = NeuralDataset.readDir(NeuralPaths.DATASET, null);
                if (ds.n < MIN_RECORDS) {
                    Path clean = NeuralPaths.CLEAN.resolve("clean.bin");
                    if (Files.exists(clean)) {
                        NeuralDataset c = new NeuralDataset(1 << 14);
                        if (NeuralDataset.read(clean, c, 0) && c.n > ds.n) ds = c;
                    }
                }
                HumanPolicy p = build(ds);
                instance = p;
                status = p == null ? "мало данных (нужно ≥ " + MIN_RECORDS + " подряд идущих тиков)"
                        : "готова, записей: " + p.n + " (" + p.n / 1200 + " мин)";
            } catch (Throwable e) {
                status = "ошибка: " + e;
            } finally {
                building = false;
            }
        }, "neural-policy");
        t.setDaemon(true);
        t.start();
    }

    private static float sl(float v) {
        return Math.copySign((float) Math.log1p(Math.abs(v)), v);
    }

    private static float wrap(float d) {
        d %= 360F;
        if (d >= 180F) d -= 360F;
        if (d < -180F) d += 360F;
        return d;
    }

    static boolean targetChanged(NeuralDataset ds, int i) {
        final int S = NeuralFeatures.SIZE;
        float d1 = ds.x[(i - 1) * S + 5] * 6F, d = ds.x[i * S + 5] * 6F;
        if (Math.abs(d - d1) > 1F) return true;
        float my = wrap(ds.x[i * S] * 180F - ds.x[(i - 1) * S] * 180F) + ds.y[(i - 1) * 2];
        float mp = ds.x[i * S + 1] * 90F - ds.x[(i - 1) * S + 1] * 90F + ds.y[(i - 1) * 2 + 1];
        float lim = (float) Math.toDegrees(Math.atan(1.2 / Math.max(0.3F, Math.min(d, d1)))) + 10F;
        return Math.abs(my) > lim || Math.abs(mp) > lim;
    }

    public static HumanPolicy build(NeuralDataset ds) {
        if (ds == null) return null;
        final int S = NeuralFeatures.SIZE;
        int cap = Math.max(1, ds.n);
        float[] c = new float[cap * D];
        float[][] a = new float[5][cap];
        boolean[] nx = new boolean[cap];
        int[] row = new int[cap];
        int m = 0;
        for (int i = 2; i < ds.n; i++) {
            if (ds.cont[i] != 1 || ds.cont[i - 1] != 1) continue;
            if (targetChanged(ds, i) || targetChanged(ds, i - 1)) continue;
            if (i + 1 < ds.n && ds.cont[i + 1] == 1 && targetChanged(ds, i + 1)) continue;
            float ey = ds.x[i * S] * 180F, ep = ds.x[i * S + 1] * 90F;
            float ey1 = ds.x[(i - 1) * S] * 180F, ep1 = ds.x[(i - 1) * S + 1] * 90F;
            float p1y = ds.y[(i - 1) * 2], p1p = ds.y[(i - 1) * 2 + 1];
            float p2y = ds.y[(i - 2) * 2], p2p = ds.y[(i - 2) * 2 + 1];
            float ly = ds.y[i * 2], lp = ds.y[i * 2 + 1];
            if (!Float.isFinite(ey + ep + ey1 + ep1 + p1y + p1p + p2y + p2p + ly + lp)) continue;
            if (Math.abs(ey) > 179F) continue;
            float my = wrap(ey - ey1) + p1y, mp = ep - ep1 + p1p;
            int o = m * D;
            c[o] = sl(ey);
            c[o + 1] = sl(ep);
            c[o + 2] = sl(p1y);
            c[o + 3] = sl(p1p);
            c[o + 4] = sl(p2y);
            c[o + 5] = sl(p2p);
            c[o + 6] = sl(my);
            c[o + 7] = sl(mp);
            c[o + 8] = sl(ds.x[i * S + 9] - ds.x[i * S + 23]);
            c[o + 9] = sl(ds.x[i * S + 10] - ds.x[i * S + 24]);
            c[o + 10] = (float) Math.log1p(ds.x[i * S + 5] * 6F);
            a[0][m] = ey; a[1][m] = ep; a[2][m] = ly; a[3][m] = lp; a[4][m] = my;
            row[m] = i;
            if (m > 0) nx[m - 1] = row[m - 1] == i - 1;
            m++;
        }
        if (m < MIN_RECORDS) return null;
        float[][] b = new float[5][];
        for (int k = 0; k < 5; k++) b[k] = java.util.Arrays.copyOf(a[k], m);
        return new HumanPolicy(m, java.util.Arrays.copyOf(c, m * D), b, java.util.Arrays.copyOf(nx, m), java.util.Arrays.copyOf(row, m));
    }

    private static boolean leavesTarget(float err, float step, float half) {
        float after = Math.abs(err - step), now = Math.abs(err);
        return after > now && after > WILD * half + 0.5F * now;
    }

    private boolean excluded(int i) {
        return row[i] >= exLo && row[i] < exHi;
    }

    public synchronized void step(float eY, float eP, float p1Y, float p1P, float p2Y, float p2P, float mY, float mP,
                                  float lat, float fwd, float dist, float[] out) {
        ticks++;
        float acc = Math.max(0F, Math.min(1F, accuracy));
        float d0 = Math.max(0.5F, dist);
        float halfW = Math.min(HALF_CAP, (float) Math.toDegrees(Math.atan(0.3 / d0)));
        float halfHRaw = (float) Math.toDegrees(Math.atan(0.9 / d0));
        float halfH = Math.min(HALF_CAP, halfHRaw);

        if (cur >= 0 && cur < n - 1 && next[cur] && !excluded(cur + 1)) {
            int c = cur + 1;
            float xY = errY[c] * signY, xP = errP[c] * signP;
            float kTol = 1.26F - 0.77F * acc, rTol = 0.27F - 0.2F * acc;
            float tolY = kTol * halfW + rTol * Math.abs(xY), tolP = kTol * 0.5F * halfHRaw + rTol * Math.abs(xP);
            boolean ok = segLen < MIN_SEGMENT || (Math.abs(wrap(eY - xY)) <= tolY && Math.abs(eP - xP) <= tolP);
            if (ok && !leavesTarget(eY, stepY[c] * signY, halfW) && !leavesTarget(eP, stepP[c] * signP, halfH)) {
                cur = c;
                segLen++;
                out[0] = stepY[c] * signY;
                out[1] = stepP[c] * signP;
                return;
            }
        }

        switches++;
        float wGoal = 1.5F + 6.5F * acc * acc;
        q[0] = sl(eY); q[1] = sl(eP); q[2] = sl(p1Y); q[3] = sl(p1P); q[4] = sl(p2Y); q[5] = sl(p2P);
        q[6] = sl(mY); q[7] = sl(mP); q[8] = sl(lat); q[9] = sl(fwd); q[10] = (float) Math.log1p(dist);
        int cnt = 0;
        float worst = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (fut[i] - i < 3 || excluded(i)) continue;
            int o = i * D;
            for (int mir = 0; mir < 4; mir++) {
                float sy = (mir & 1) == 0 ? 1F : -1F, sp = (mir & 2) == 0 ? 1F : -1F;
                float d = 0F;
                for (int j = 0; j < D; j++) {
                    float v = ctx[o + j];
                    if (YAW_DIM[j]) v *= sy;
                    else if (PITCH_DIM[j]) v *= sp;
                    float t = q[j] - v;
                    d += W[j] * t * t;
                    if (cnt == K && d >= worst) break;
                }
                if (cnt == K && d >= worst) continue;
                if (leavesTarget(eY, stepY[i] * sy, halfW) || leavesTarget(eP, stepP[i] * sp, halfH)) continue;
                int f = fut[i];
                float pY = errY[f] * sy + wrap(eY - errY[i] * sy) + MOTION_KEEP * ((f - i) * mY - futMotY[i] * sy);
                float pP = errP[f] * sp + (eP - errP[i] * sp);
                float uY = pY / halfW, uP = pP / halfH;
                d += wGoal * (float) (Math.log1p(uY * uY) + Math.log1p(uP * uP));
                if (cnt == K && d >= worst) continue;
                int pos = cnt < K ? cnt++ : K - 1;
                while (pos > 0 && bestD[pos - 1] > d) {
                    bestD[pos] = bestD[pos - 1];
                    bestI[pos] = bestI[pos - 1];
                    pos--;
                }
                bestD[pos] = d;
                bestI[pos] = i * 4 + mir;
                if (cnt == K) worst = bestD[K - 1];
            }
        }
        if (cnt == 0) {
            cur = -1;
            out[0] = 0F;
            out[1] = 0F;
            return;
        }
        float sum = 0F;
        for (int i = 0; i < cnt; i++) sum += (float) Math.exp(-(bestD[i] - bestD[0]) / TEMP);
        float r = ThreadLocalRandom.current().nextFloat() * sum;
        int pick = bestI[cnt - 1];
        for (int i = 0; i < cnt; i++) {
            r -= (float) Math.exp(-(bestD[i] - bestD[0]) / TEMP);
            if (r <= 0F) {
                pick = bestI[i];
                break;
            }
        }
        cur = pick / 4;
        signY = (pick & 1) == 0 ? 1F : -1F;
        signP = (pick & 2) == 0 ? 1F : -1F;
        segLen = 1;
        out[0] = stepY[cur] * signY;
        out[1] = stepP[cur] * signP;
    }
}
