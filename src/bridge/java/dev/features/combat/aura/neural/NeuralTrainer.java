package dev.features.combat.aura.neural;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class NeuralTrainer {

    private static final int S = NeuralFeatures.SIZE;
    private static final int L = NeuralDataset.LABELS;
    public static final int[] DIMS = {S, 512, 512, 416, L};
    private static final int BLOCK = 256;
    private static final int MIN_SAMPLES = 2000;

    private static volatile boolean running;
    private static volatile boolean stop;
    private static Thread thread;
    public static volatile String lastReport = "";

    private NeuralTrainer() {
    }

    public static final class Options {
        public int epochs = 512;
        public int clEpochs = 12;
        public int base = 0;
        public int clRounds = 2;
        public int folds = 3;
        public float lr = 2e-3F;
        public float huber = 0.25F;
        public float trimMax = 0.08F;
        public float maxDropPerRound = 0.15F;
        public int batch = 256;
        public long seed = 1234L;
        public boolean useGpu = true;
    }

    public static final class Outcome {
        public NeuralNet net;
        public float[] sigma;
        public boolean[] active;
        public boolean[] isVal;
        public float valLoss, baselineLoss;
        public float medErrDeg, baselineMedErrDeg;
        public int trainSamples, noiseDropped, softCorrected;
        public boolean accepted;
        public String message = "";
    }

    private interface EpochHook {
        void onEpoch(int epoch, float trainLoss);
    }

    public static boolean isRunning() {
        return running;
    }

    public static void stop() {
        stop = true;
    }

    private static volatile boolean forceCpu;

    public static synchronized boolean start(Consumer<String> log) {
        return start(log, false);
    }

    public static synchronized boolean start(Consumer<String> log, boolean cpuOnly) {
        if (running) return false;
        forceCpu = cpuOnly;
        running = true;
        stop = false;
        thread = new Thread(() -> {
            try {
                runPipeline(log);
            } catch (Throwable t) {
                NeuralStats.phase = NeuralStats.Phase.FAILED;
                NeuralStats.phaseDetail = String.valueOf(t);
                log.accept("Ошибка обучения: " + t);
            } finally {
                running = false;
            }
        }, "neural-trainer");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
        return true;
    }

    private static void runPipeline(Consumer<String> log) throws IOException {
        NeuralPaths.ensureDirs();
        NeuralStats.phase = NeuralStats.Phase.LOADING;
        NeuralStats.phaseDetail = "Чтение датасета";
        int[] files = new int[1];
        NeuralDataset raw = NeuralDataset.readDir(NeuralPaths.DATASET, files);
        log.accept("Загружено " + raw.n + " сэмплов из " + files[0] + " файлов");
        if (raw.n < MIN_SAMPLES) {
            fail(log, "Слишком мало данных (" + raw.n + " < " + MIN_SAMPLES + "). Запишите больше через .neural record on");
            return;
        }
        if (stop) {
            cancelled(log);
            return;
        }

        NeuralStats.phase = NeuralStats.Phase.CLEANING;
        NeuralStats.phaseDetail = "Очистка датасета";
        DatasetCleaner.Result cleaned = DatasetCleaner.clean(raw);
        NeuralDataset ds = cleaned.data;
        NeuralStats.datasetSamples = ds.n;
        NeuralStats.datasetDropped = raw.n - ds.n;
        log.accept("Очистка: осталось " + ds.n + " из " + raw.n + ", исправлено меток: " + cleaned.corrected
                + (cleaned.dropped.isEmpty() ? "" : ", отброшено: " + cleaned.dropped));
        if (ds.n < MIN_SAMPLES) {
            fail(log, "После очистки осталось слишком мало данных (" + ds.n + ")");
            return;
        }
        NeuralDataset.write(ds, NeuralPaths.CLEAN.resolve("clean.bin"),
                NeuralMc.sensitivity());

        HumanPolicy.rebuildAsync();
        Options opt = new Options();
        opt.useGpu = !forceCpu;
        int[] base = new int[1];
        ds = prepare(ds, base, log);
        if (base[0] < 1000) {
            fail(log, "После отбора «осознанных» наводок осталось " + base[0] + " сэмплов (нужно ≥ 1000). Запишите больше боёв с прицеливанием на цель");
            return;
        }
        opt.base = base[0];
        NeuralStats.datasetSamples = ds.n;
        Outcome out = fit(ds, opt, log, true);
        if (out == null) {
            cancelled(log);
            return;
        }

        writeReport(raw.n, cleaned, out);

        if (!out.accepted) {
            fail(log, "Качество недостаточно: " + out.message + " (модель не экспортирована)");
            return;
        }

        NeuralStats.phase = NeuralStats.Phase.EXPORTING;
        NeuralStats.phaseDetail = "Экспорт ONNX";
        out.net.save(NeuralPaths.MODEL_WEIGHTS);
        if (out.sigma != null) OnnxExporter.sigmaProfile = out.sigma;
        OnnxExporter.export(out.net, NeuralPaths.MODEL_ONNX_TMP);
        float diff = OnnxSession.verify(out.net, NeuralPaths.MODEL_ONNX_TMP, 64);
        if (Float.isNaN(diff) || diff > 1e-4F) {
            fail(log, "Проверка ONNX не пройдена (расхождение " + diff + "; " + OnnxSession.lastError() + ")");
            return;
        }
        OnnxSession.unload();
        Files.move(NeuralPaths.MODEL_ONNX_TMP, NeuralPaths.MODEL_ONNX, StandardCopyOption.REPLACE_EXISTING);
        boolean loaded = OnnxSession.load(NeuralPaths.MODEL_ONNX);

        NeuralStats.phase = NeuralStats.Phase.DONE;
        NeuralStats.phaseDetail = loaded ? "Модель загружена" : "Модель сохранена, загрузка не удалась";
        log.accept(String.format(Locale.ROOT,
                "Готово: медианная ошибка %.2f° (базовая %.2f°), расхождение ONNX %.1e. %s",
                out.medErrDeg, out.baselineMedErrDeg, diff,
                loaded ? "Модель загружена в ONNX Runtime." : "ONNX Runtime: " + OnnxSession.lastError()));
    }

    private static NeuralDataset prepare(NeuralDataset src, int[] baseOut, Consumer<String> log) {
        boolean[] keep = new boolean[src.n];
        for (int i = 0; i < src.n; i++) {
            float ey = src.x[i * S + NeuralFeatures.F_ERR_YAW] * 180F;
            float ep = src.x[i * S + NeuralFeatures.F_ERR_PITCH] * 90F;
            float ly = src.y[i * L], lp = src.y[i * L + 1];
            double mag = Math.hypot(ey, ep);
            if (mag <= 4.0) {
                keep[i] = Math.hypot(ly, lp) <= 3.0 * mag + 3.0;
            } else {
                double proj = (ly * ey + lp * ep) / (mag * mag);
                keep[i] = proj >= 0.04 && proj <= 1.4;
            }
        }
        NeuralDataset f = src.filter(keep);
        baseOut[0] = f.n;
        fitBaseline(f, log);
        NeuralDataset out = new NeuralDataset(Math.max(1, f.n * 2));
        float[] tmp = new float[S];
        float[] bl = new float[2];
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < f.n; i++) {
                System.arraycopy(f.x, i * S, tmp, 0, S);
                float ly = f.y[i * L], lp = f.y[i * L + 1];
                if (pass == 1) {
                    NeuralFeatures.mirror(tmp);
                    ly = -ly;
                }
                NeuralFeatures.baselineFromFeatures(tmp, 0, bl);
                out.add(tmp, ly - bl[0], lp - bl[1], f.cont[i] == 1, f.session[i]);
            }
        }
        log.accept("Отбор намерения: " + f.n + " из " + src.n + " сэмплов, с зеркальной аугментацией — " + out.n);
        return out;
    }

    private static void fitBaseline(NeuralDataset f, Consumer<String> log) {
        int m = Math.min(f.n, 20000);
        if (m < 500) return;
        int stride = Math.max(1, f.n / m);
        float[] p = NeuralFeatures.defaultBaseParams();
        float[] bl = new float[2];
        float[] mult = {0.7F, 0.85F, 1F, 1.15F, 1.4F};
        for (int pass = 0; pass < 3; pass++) {
            for (int axis = 0; axis < 2; axis++) {
                for (int q = 0; q < 3; q++) {
                    int idx = axis * 3 + q;
                    float bestV = p[idx], bestCost = Float.MAX_VALUE;
                    float orig = p[idx];
                    for (float mu : mult) {
                        p[idx] = orig * mu;
                        double cost = 0;
                        int cnt = 0;
                        for (int i = 0; i < f.n; i += stride) {
                            float[] x = f.x;
                            int o = i * S;
                            NeuralFeatures.baseline(x[o + NeuralFeatures.F_ERR_YAW] * 180F, x[o + NeuralFeatures.F_HIST_START] * 30F,
                                    x[o + NeuralFeatures.F_EV_YAW] * 10F, x[o + NeuralFeatures.F_ERR_PITCH] * 90F,
                                    x[o + NeuralFeatures.F_HIST_START + 1] * 30F, x[o + NeuralFeatures.F_EV_YAW + 1] * 10F, bl, p);
                            cost += Math.min(6.0, Math.abs(f.y[i * L + axis] - bl[axis]));
                            cnt++;
                        }
                        cost /= Math.max(1, cnt);
                        if (cost < bestCost) {
                            bestCost = (float) cost;
                            bestV = p[idx];
                        }
                    }
                    p[idx] = bestV;
                }
            }
        }
        float[] d = NeuralFeatures.defaultBaseParams();
        for (int i = 0; i < p.length; i++) p[i] = Math.max(p[i], d[i] * 0.6F);
        NeuralFeatures.baseParams = p;
        log.accept("Регулятор подогнан под вашу руку: " + NeuralFeatures.encodeBase(p));
    }

    private static void fail(Consumer<String> log, String msg) {
        NeuralStats.phase = NeuralStats.Phase.FAILED;
        NeuralStats.phaseDetail = msg;
        log.accept(msg);
    }

    private static void cancelled(Consumer<String> log) {
        NeuralStats.phase = NeuralStats.Phase.IDLE;
        NeuralStats.phaseDetail = "Остановлено";
        log.accept("Обучение остановлено");
    }

    private static int plannedEpochs, doneEpochs;
    private static long fitStartNanos;

    private static void tickProgress(float trainLoss) {
        doneEpochs++;
        NeuralStats.epoch = doneEpochs;
        NeuralStats.totalEpochs = plannedEpochs;
        NeuralStats.trainLoss = trainLoss;
        double elapsed = (System.nanoTime() - fitStartNanos) / 1e9;
        NeuralStats.etaSeconds = (long) (elapsed / Math.max(1, doneEpochs) * Math.max(0, plannedEpochs - doneEpochs));
    }

    static Outcome fit(NeuralDataset ds, Options o, Consumer<String> log, boolean publishStats) {
        int n = ds.n;
        final int base = o.base > 0 ? o.base : n;
        Outcome out = new Outcome();
        out.isVal = new boolean[n];
        out.active = new boolean[n];
        for (int i = 0; i < n; i++) {
            long h = ((long) ((i % base) / BLOCK) * 2654435761L) >>> 8;
            out.isVal[i] = (h % 10) == 0;
            out.active[i] = !out.isVal[i];
        }
        int[] valIdx = indices(out.isVal, true);

        NeuralNet net = new NeuralNet(DIMS);
        double[] sum = new double[S], sq = new double[S];
        int trainN = 0;
        for (int i = 0; i < n; i++) {
            if (out.isVal[i]) continue;
            trainN++;
            for (int k = 0; k < S; k++) {
                double v = ds.x[i * S + k];
                sum[k] += v;
                sq[k] += v * v;
            }
        }
        for (int k = 0; k < S; k++) {
            double m = sum[k] / Math.max(1, trainN);
            double var = sq[k] / Math.max(1, trainN) - m * m;
            double sd = Math.sqrt(Math.max(var, 0));
            net.mean[k] = (float) m;
            net.std[k] = sd < 1e-3 ? 1F : (float) sd;
        }
        float[] xn = new float[n * S];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < S; k++) xn[i * S + k] = net.normalized(ds.x[i * S + k], k);
        }
        float[] target = new float[n * L];
        for (int i = 0; i < n * L; i++) target[i] = ds.y[i] / NeuralFeatures.LABEL_SCALE;

        int clTotal = o.clRounds * o.folds * o.clEpochs;
        plannedEpochs = clTotal + o.epochs;
        doneEpochs = 0;
        fitStartNanos = System.nanoTime();

        GpuCompute gpu = null;
        if (o.useGpu) {
            gpu = GpuCompute.create(log);
            log.accept(gpu != null ? "Обучение на GPU: " + gpu.summary()
                    : "Обучение на CPU (" + threads() + " потоков)");
        } else {
            log.accept("Обучение на CPU (" + threads() + " потоков)");
        }
        if (publishStats) NeuralStats.device = gpu != null ? "GPU " + gpu.deviceName : "CPU";
        ExecutorService exec = Executors.newFixedThreadPool(threads(), r -> {
            Thread t = new Thread(r, "neural-worker");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        try {
            Pool pool = new Pool(exec, threads());
            float[] loss = new float[n];

            float[] zeroLoss = new float[valIdx.length];
            float[] zeroErr = new float[valIdx.length];
            for (int q = 0; q < valIdx.length; q++) {
                int i = valIdx[q];
                float l = 0F;
                for (int k = 0; k < L; k++) l += huber(target[i * L + k], o.huber);
                zeroLoss[q] = l;
                zeroErr[q] = (float) Math.hypot(target[i * L], target[i * L + 1]) * NeuralFeatures.LABEL_SCALE;
            }
            out.baselineLoss = trimmedMean(zeroLoss, 0.05F);
            out.baselineMedErrDeg = median(zeroErr);

            if (publishStats) NeuralStats.phase = NeuralStats.Phase.CROSS_CHECK;
            for (int r = 0; r < o.clRounds; r++) {
                if (stop) return null;
                if (publishStats) NeuralStats.phaseDetail = "Раунд " + (r + 1) + "/" + o.clRounds;
                int[] act = indices(out.active, true);
                float[] oofLoss = new float[n];
                float[] oofPred = new float[n * L];
                for (int f = 0; f < o.folds; f++) {
                    if (stop) return null;
                    final int fold = f;
                    int[] tr = filter(act, i -> ((i % base) / BLOCK) % o.folds != fold);
                    int[] ev = filter(act, i -> ((i % base) / BLOCK) % o.folds == fold);
                    NeuralNet m = new NeuralNet(DIMS);
                    m.randomInit(o.seed + r * 31L + f);
                    trainModel(m, xn, target, tr, o.clEpochs, o.lr, o, 0.08F, loss, pool,
                            o.seed + r * 131L + f, gpu, log, (e, tl) -> tickProgress(tl));
                    if (stop) return null;
                    evalPass(m, xn, target, ev, o.huber, oofLoss, oofPred, pool);
                }
                float[] ls = new float[act.length];
                for (int q = 0; q < act.length; q++) ls[q] = oofLoss[act[q]];
                float med = median(ls);
                float[] dev = new float[ls.length];
                for (int q = 0; q < ls.length; q++) dev[q] = Math.abs(ls[q] - med);
                float mad = median(dev) * 1.4826F;
                float hi = med + 6F * Math.max(mad, 1e-4F);
                float mid = med + 3F * Math.max(mad, 1e-4F);

                List<Integer> over = new ArrayList<>();
                for (int i : act) if (oofLoss[i] > hi) over.add(i);
                over.sort((a, b) -> Float.compare(oofLoss[b], oofLoss[a]));
                int cap = (int) (act.length * o.maxDropPerRound);
                int dropped = Math.min(cap, over.size());
                for (int q = 0; q < dropped; q++) out.active[over.get(q)] = false;
                out.noiseDropped += dropped;

                int soft = 0;
                for (int i : act) {
                    if (!out.active[i]) continue;
                    if (oofLoss[i] > mid) {
                        for (int k = 0; k < L; k++) {
                            target[i * L + k] = 0.5F * target[i * L + k] + 0.5F * oofPred[i * L + k];
                        }
                        soft++;
                    }
                }
                out.softCorrected += soft;
                if (publishStats) NeuralStats.datasetDropped += dropped;
                log.accept(String.format(Locale.ROOT,
                        "Кросс-проверка %d/%d: отброшено шума %d, мягко исправлено %d (медиана потерь %.4f, порог %.4f)",
                        r + 1, o.clRounds, dropped, soft, med, hi));
            }

            if (publishStats) {
                NeuralStats.phase = NeuralStats.Phase.TRAINING;
                NeuralStats.phaseDetail = "Обучение модели";
            }
            int[] fin = indices(out.active, true);
            out.trainSamples = fin.length;
            net.randomInit(o.seed);
            final NeuralNet[] best = {net.copy()};
            final float[] bestVal = {Float.MAX_VALUE};
            final float[] valLossBuf = new float[n];
            final float[] valPredBuf = new float[n * L];
            trainModel(net, xn, target, fin, o.epochs, o.lr, o, o.trimMax, loss, pool, o.seed + 7, gpu, log, (e, tl) -> {
                evalPass(net, xn, target, valIdx, o.huber, valLossBuf, valPredBuf, pool);
                float[] vl = new float[valIdx.length];
                for (int q = 0; q < vl.length; q++) vl[q] = valLossBuf[valIdx[q]];
                float v = trimmedMean(vl, 0.05F);
                if (v < bestVal[0]) {
                    bestVal[0] = v;
                    best[0] = net.copy();
                }
                if (publishStats) NeuralStats.valLoss = v;
                tickProgress(tl);
            });
            if (stop) return null;

            NeuralNet finalNet = best[0];
            out.net = finalNet;
            evalPass(finalNet, xn, target, valIdx, o.huber, valLossBuf, valPredBuf, pool);
            float[] vl = new float[valIdx.length];
            float[] ve = new float[valIdx.length];
            for (int q = 0; q < vl.length; q++) {
                int i = valIdx[q];
                vl[q] = valLossBuf[i];
                ve[q] = (float) Math.hypot(valPredBuf[i * L] - target[i * L], valPredBuf[i * L + 1] - target[i * L + 1])
                        * NeuralFeatures.LABEL_SCALE;
            }
            out.valLoss = trimmedMean(vl, 0.05F);
            out.medErrDeg = median(ve);

            float[] sg = NeuralRotation.defaultSigma();
            for (int axis = 0; axis < L; axis++) {
                for (int b = 0; b < NeuralRotation.SIGMA_BINS; b++) {
                    List<Float> r = new ArrayList<>();
                    for (int i : valIdx) {
                        float ey = ds.x[i * S] * 180F, ep = ds.x[i * S + 1] * 90F;
                        if (NeuralRotation.sigmaBin((float) Math.hypot(ey, ep)) != b) continue;
                        r.add((valPredBuf[i * L + axis] - target[i * L + axis]) * NeuralFeatures.LABEL_SCALE);
                    }
                    if (r.size() < 30) continue;
                    float[] a = new float[r.size()];
                    for (int q = 0; q < a.length; q++) a[q] = r.get(q);
                    float med = median(a);
                    for (int q = 0; q < a.length; q++) a[q] = Math.abs(a[q] - med);
                    sg[axis * NeuralRotation.SIGMA_BINS + b] = Math.max(0.03F, Math.min(3F, median(a) * 1.4826F));
                }
            }
            out.sigma = sg;

            float activeFraction = fin.length / (float) Math.max(1, trainN);
            boolean better = out.valLoss < 0.98F * out.baselineLoss;
            boolean enough = activeFraction >= 0.3F;
            out.accepted = better && enough;
            out.message = String.format(Locale.ROOT,
                    "val-loss %.4f против базового %.4f, медианная ошибка %.2f° против %.2f°, использовано %.0f%% данных",
                    out.valLoss, out.baselineLoss, out.medErrDeg, out.baselineMedErrDeg, activeFraction * 100F);
            return out;
        } finally {
            exec.shutdownNow();
            if (gpu != null) gpu.close();
        }
    }

    private static int threads() {
        return Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 2));
    }

    private static void trainModel(NeuralNet net, float[] xn, float[] tg, int[] idx, int epochs, float lr0,
                                   Options o, float trimMax, float[] lossOut, Pool pool, long seed,
                                   GpuCompute gpu, Consumer<String> log, EpochHook hook) {
        int m = idx.length;
        if (m == 0) return;
        GpuCompute.Session gs = null;
        if (gpu != null && !gpu.failed) {
            try {
                gs = gpu.session(net, xn, tg, xn.length / S, o.batch, S, L);
            } catch (Throwable t) {
                gpu.failed = true;
                log.accept("GPU: не удалось начать обучение (" + GpuCompute.describe(t) + ") — продолжаю на CPU");
            }
        }
        try {
            trainLoop(net, xn, tg, idx, epochs, lr0, o, trimMax, lossOut, pool, seed, gpu, log, hook, m, gs);
        } finally {
            if (gs != null) gs.close();
        }
    }

    private static void trainLoop(NeuralNet net, float[] xn, float[] tg, int[] idx, int epochs, float lr0,
                                  Options o, float trimMax, float[] lossOut, Pool pool, long seed,
                                  GpuCompute gpu, Consumer<String> log, EpochHook hook, int m, GpuCompute.Session gs) {
        Adam adam = null;
        int[] order = idx.clone();
        Random rnd = new Random(seed);
        for (int i : idx) lossOut[i] = 0F;
        float[] tmp = new float[m];
        int warm = Math.max(1, epochs / 4);

        for (int e = 0; e < epochs; e++) {
            if (stop) return;
            float frac = 0F;
            if (trimMax > 0F && e >= warm) {
                frac = trimMax * Math.min(1F, (e - warm + 1) / (0.35F * epochs + 1F));
            }
            float thresh = Float.POSITIVE_INFINITY;
            if (frac > 0F) {
                for (int q = 0; q < m; q++) tmp[q] = lossOut[idx[q]];
                Arrays.sort(tmp);
                thresh = tmp[Math.min(m - 1, (int) ((1F - frac) * (m - 1)))];
            }
            for (int q = m - 1; q > 0; q--) {
                int j = rnd.nextInt(q + 1);
                int t = order[q];
                order[q] = order[j];
                order[j] = t;
            }
            float lr = lr0 * (0.05F + 0.95F * 0.5F * (1F + (float) Math.cos(Math.PI * e / Math.max(1, epochs))));
            double lossSum = 0;
            long lossCnt = 0;
            if (gs != null) {
                try {
                    double mean = gs.epoch(order, m, idx, lr, thresh, o.huber, lossOut);
                    hook.onEpoch(e, (float) mean);
                    continue;
                } catch (Throwable t) {
                    gpu.failed = true;
                    gs.close();
                    gs = null;
                    log.accept("GPU: сбой на эпохе " + (e + 1) + " (" + GpuCompute.describe(t) + ") — дальше на CPU");
                }
            }
            if (adam == null) adam = new Adam(net);
            for (int s = 0; s < m; s += o.batch) {
                int end = Math.min(m, s + o.batch);
                pool.step(net, xn, tg, order, s, end, o.huber, thresh, lossOut);
                lossSum += pool.lastLossSum;
                lossCnt += pool.lastCount;
                adam.step(net, pool.gradW(), pool.gradB(), Math.max(1, pool.lastActive), lr);
            }
            hook.onEpoch(e, (float) (lossSum / Math.max(1, lossCnt)));
        }
    }

    private static void evalPass(NeuralNet net, float[] xn, float[] tg, int[] idx, float huber,
                                 float[] lossOut, float[] predOut, Pool pool) {
        pool.eval(net, xn, tg, idx, huber, lossOut, predOut);
    }

    private static final class Adam {
        final float[][] mw, vw, mb, vb;
        int t;

        Adam(NeuralNet net) {
            int n = net.layers();
            mw = new float[n][];
            vw = new float[n][];
            mb = new float[n][];
            vb = new float[n][];
            for (int l = 0; l < n; l++) {
                mw[l] = new float[net.w[l].length];
                vw[l] = new float[net.w[l].length];
                mb[l] = new float[net.b[l].length];
                vb[l] = new float[net.b[l].length];
            }
        }

        void step(NeuralNet net, float[][] gw, float[][] gb, int count, float lr) {
            t++;
            final float b1 = 0.9F, b2 = 0.999F, eps = 1e-8F, wd = 1e-5F;
            float c1 = 1F - (float) Math.pow(b1, t);
            float c2 = 1F - (float) Math.pow(b2, t);
            float inv = 1F / count;
            for (int l = 0; l < net.layers(); l++) {
                float[] w = net.w[l];
                for (int i = 0; i < w.length; i++) {
                    float g = gw[l][i] * inv + wd * w[i];
                    mw[l][i] = b1 * mw[l][i] + (1F - b1) * g;
                    vw[l][i] = b2 * vw[l][i] + (1F - b2) * g * g;
                    w[i] -= lr * (mw[l][i] / c1) / ((float) Math.sqrt(vw[l][i] / c2) + eps);
                }
                float[] b = net.b[l];
                for (int i = 0; i < b.length; i++) {
                    float g = gb[l][i] * inv;
                    mb[l][i] = b1 * mb[l][i] + (1F - b1) * g;
                    vb[l][i] = b2 * vb[l][i] + (1F - b2) * g * g;
                    b[i] -= lr * (mb[l][i] / c1) / ((float) Math.sqrt(vb[l][i] / c2) + eps);
                }
            }
        }
    }

    private static final class Work {
        final float[][] a;
        final float[][] d;
        final float[][] gw, gb;
        double lossSum;
        int count, active;

        Work(int[] dims) {
            int layers = dims.length - 1;
            a = new float[dims.length][];
            d = new float[dims.length][];
            for (int i = 0; i < dims.length; i++) {
                a[i] = new float[dims[i]];
                d[i] = new float[dims[i]];
            }
            gw = new float[layers][];
            gb = new float[layers][];
            for (int l = 0; l < layers; l++) {
                gw[l] = new float[dims[l] * dims[l + 1]];
                gb[l] = new float[dims[l + 1]];
            }
        }

        void forward(NeuralNet net, float[] xn, int sample) {
            System.arraycopy(xn, sample * S, a[0], 0, S);
            int layers = net.layers();
            for (int l = 0; l < layers; l++) {
                int in = net.dims[l], o = net.dims[l + 1];
                float[] w = net.w[l], al = a[l], an = a[l + 1];
                for (int j = 0; j < o; j++) {
                    float s = net.b[l][j];
                    int base = j * in;
                    for (int i = 0; i < in; i++) s += w[base + i] * al[i];
                    an[j] = (l == layers - 1) ? s : (float) Math.tanh(s);
                }
            }
        }

        void zeroGrads() {
            for (float[] g : gw) Arrays.fill(g, 0F);
            for (float[] g : gb) Arrays.fill(g, 0F);
            lossSum = 0;
            count = 0;
            active = 0;
        }

        void backward(NeuralNet net, float[] grad) {
            int layers = net.layers();
            System.arraycopy(grad, 0, d[layers], 0, L);
            for (int l = layers - 1; l >= 0; l--) {
                int in = net.dims[l], o = net.dims[l + 1];
                float[] w = net.w[l], al = a[l], dn = d[l + 1], dl = d[l];
                if (l > 0) Arrays.fill(dl, 0F);
                for (int j = 0; j < o; j++) {
                    float dj = dn[j];
                    gb[l][j] += dj;
                    int base = j * in;
                    for (int i = 0; i < in; i++) gw[l][base + i] += dj * al[i];
                    if (l > 0) for (int i = 0; i < in; i++) dl[i] += dj * w[base + i];
                }
                if (l > 0) for (int i = 0; i < in; i++) dl[i] *= (1F - al[i] * al[i]);
            }
        }
    }

    private static final class Pool {
        final ExecutorService exec;
        final int threads;
        final Work[] work;
        double lastLossSum;
        long lastCount;
        int lastActive;

        Pool(ExecutorService exec, int threads) {
            this.exec = exec;
            this.threads = threads;
            work = new Work[threads];
            for (int i = 0; i < threads; i++) work[i] = new Work(DIMS);
        }

        float[][] gradW() {
            return work[0].gw;
        }

        float[][] gradB() {
            return work[0].gb;
        }

        void step(NeuralNet net, float[] xn, float[] tg, int[] order, int from, int to,
                  float hub, float thresh, float[] lossOut) {
            int len = to - from;
            int chunk = (len + threads - 1) / threads;
            List<Callable<Void>> jobs = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int w = t;
                final int a = from + t * chunk;
                final int b = Math.min(to, a + chunk);
                jobs.add(() -> {
                    Work wk = work[w];
                    wk.zeroGrads();
                    float[] grad = new float[L];
                    for (int q = a; q < b; q++) {
                        int i = order[q];
                        wk.forward(net, xn, i);
                        float[] y = wk.a[net.layers()];
                        float l = 0F;
                        for (int k = 0; k < L; k++) {
                            float e = y[k] - tg[i * L + k];
                            l += huber(e, hub);
                            grad[k] = Math.max(-hub, Math.min(hub, e));
                        }
                        lossOut[i] = l;
                        wk.lossSum += l;
                        wk.count++;
                        if (l <= thresh) {
                            wk.backward(net, grad);
                            wk.active++;
                        }
                    }
                    return null;
                });
            }
            run(jobs);
            double ls = 0;
            long cnt = 0;
            int act = 0;
            for (int t = 0; t < threads; t++) {
                Work wk = work[t];
                ls += wk.lossSum;
                cnt += wk.count;
                act += wk.active;
                if (t == 0) continue;
                for (int l = 0; l < wk.gw.length; l++) {
                    float[] dst = work[0].gw[l], src = wk.gw[l];
                    for (int i = 0; i < dst.length; i++) dst[i] += src[i];
                    float[] db = work[0].gb[l], sb = wk.gb[l];
                    for (int i = 0; i < db.length; i++) db[i] += sb[i];
                }
            }
            lastLossSum = ls;
            lastCount = cnt;
            lastActive = act;
        }

        void eval(NeuralNet net, float[] xn, float[] tg, int[] idx, float hub, float[] lossOut, float[] predOut) {
            int len = idx.length;
            if (len == 0) return;
            int chunk = (len + threads - 1) / threads;
            List<Callable<Void>> jobs = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                final int w = t;
                final int a = t * chunk;
                final int b = Math.min(len, a + chunk);
                jobs.add(() -> {
                    Work wk = work[w];
                    for (int q = a; q < b; q++) {
                        int i = idx[q];
                        wk.forward(net, xn, i);
                        float[] y = wk.a[net.layers()];
                        float l = 0F;
                        for (int k = 0; k < L; k++) {
                            l += huber(y[k] - tg[i * L + k], hub);
                            predOut[i * L + k] = y[k];
                        }
                        lossOut[i] = l;
                    }
                    return null;
                });
            }
            run(jobs);
        }

        private void run(List<Callable<Void>> jobs) {
            try {
                for (var f : exec.invokeAll(jobs)) f.get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    private static float huber(float e, float d) {
        float a = Math.abs(e);
        return a <= d ? 0.5F * e * e : d * (a - 0.5F * d);
    }

    private static int[] indices(boolean[] mask, boolean value) {
        int c = 0;
        for (boolean b : mask) if (b == value) c++;
        int[] r = new int[c];
        c = 0;
        for (int i = 0; i < mask.length; i++) if (mask[i] == value) r[c++] = i;
        return r;
    }

    private static int[] filter(int[] src, java.util.function.IntPredicate p) {
        int c = 0;
        for (int v : src) if (p.test(v)) c++;
        int[] r = new int[c];
        c = 0;
        for (int v : src) if (p.test(v)) r[c++] = v;
        return r;
    }

    private static float median(float[] a) {
        if (a.length == 0) return 0F;
        float[] t = a.clone();
        Arrays.sort(t);
        return (t.length & 1) == 1 ? t[t.length / 2] : 0.5F * (t[t.length / 2 - 1] + t[t.length / 2]);
    }

    private static float trimmedMean(float[] a, float trim) {
        if (a.length == 0) return 0F;
        float[] t = a.clone();
        Arrays.sort(t);
        int keep = Math.max(1, (int) (t.length * (1F - trim)));
        double s = 0;
        for (int i = 0; i < keep; i++) s += t[i];
        return (float) (s / keep);
    }

    private static void writeReport(int rawCount, DatasetCleaner.Result cleaned, Outcome out) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("{\n");
        sb.append("  \"raw_samples\": ").append(rawCount).append(",\n");
        sb.append("  \"after_cleaning\": ").append(cleaned.data.n).append(",\n");
        sb.append("  \"cleaner_corrected_labels\": ").append(cleaned.corrected).append(",\n");
        sb.append("  \"cleaner_dropped\": {");
        boolean first = true;
        for (Map.Entry<String, Integer> e : cleaned.dropped.entrySet()) {
            if (!first) sb.append(", ");
            sb.append('"').append(e.getKey()).append("\": ").append(e.getValue());
            first = false;
        }
        sb.append("},\n");
        sb.append("  \"train_noise_dropped\": ").append(out.noiseDropped).append(",\n");
        sb.append("  \"train_soft_corrected\": ").append(out.softCorrected).append(",\n");
        sb.append("  \"train_samples_used\": ").append(out.trainSamples).append(",\n");
        sb.append(String.format(Locale.ROOT, "  \"val_loss\": %.6f,\n", out.valLoss));
        sb.append(String.format(Locale.ROOT, "  \"baseline_val_loss\": %.6f,\n", out.baselineLoss));
        sb.append(String.format(Locale.ROOT, "  \"median_error_deg\": %.4f,\n", out.medErrDeg));
        sb.append(String.format(Locale.ROOT, "  \"baseline_median_error_deg\": %.4f,\n", out.baselineMedErrDeg));
        sb.append("  \"accepted\": ").append(out.accepted).append(",\n");
        sb.append("  \"message\": \"").append(out.message.replace("\"", "'")).append("\"\n");
        sb.append("}\n");
        lastReport = sb.toString();
        try {
            Files.writeString(NeuralPaths.REPORT, lastReport);
        } catch (IOException ignored) {
        }
    }

    public static synchronized boolean selfTest(Consumer<String> log) {
        if (running) return false;
        running = true;
        stop = false;
        Thread t = new Thread(() -> {
            try {
                runSelfTest(log);
            } catch (Throwable e) {
                log.accept("Самотест: ошибка " + e);
            } finally {
                running = false;
            }
        }, "neural-selftest");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
        return true;
    }

    private static void runSelfTest(Consumer<String> log) {
        Random rnd = new Random(42);
        int n = 30000;
        NeuralDataset ds = new NeuralDataset(n);
        boolean[] noise = new boolean[n];
        float[] f = new float[S];
        float[] truth = new float[n * L];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < S; k++) f[k] = (float) rnd.nextGaussian();
            float ty = 0.6F * (float) Math.tanh(1.2 * f[0]) + 0.2F * f[1];
            float tp = 0.4F * (float) Math.tanh(f[2]) - 0.2F * f[3];
            truth[i * L] = ty;
            truth[i * L + 1] = tp;
            float ly = ty + (float) rnd.nextGaussian() * 0.03F;
            float lp = tp + (float) rnd.nextGaussian() * 0.03F;
            if (rnd.nextFloat() < 0.10F) {
                noise[i] = true;
                ly = (rnd.nextBoolean() ? 1 : -1) * (1.5F + rnd.nextFloat() * 2.5F);
                lp = (rnd.nextBoolean() ? 1 : -1) * (1.5F + rnd.nextFloat() * 2.5F);
            }
            ds.add(f, ly * NeuralFeatures.LABEL_SCALE, lp * NeuralFeatures.LABEL_SCALE, false, 0);
        }
        Options o = new Options();
        o.epochs = 15;
        o.clEpochs = 6;
        NeuralStats.phase = NeuralStats.Phase.CROSS_CHECK;
        NeuralStats.phaseDetail = "Самотест";
        Outcome out = fit(ds, o, log, false);
        if (out == null) {
            log.accept("Самотест остановлен");
            return;
        }
        int noiseTrain = 0, caught = 0, cleanTrain = 0, falseDrop = 0;
        for (int i = 0; i < n; i++) {
            if (out.isVal[i]) continue;
            if (noise[i]) {
                noiseTrain++;
                if (!out.active[i]) caught++;
            } else {
                cleanTrain++;
                if (!out.active[i]) falseDrop++;
            }
        }
        float[] x = new float[S];
        float[] y = new float[L];
        double se = 0;
        int tests = 3000;
        for (int i = 0; i < tests; i++) {
            for (int k = 0; k < S; k++) x[k] = (float) rnd.nextGaussian();
            out.net.forward(x, y);
            float ty = 0.6F * (float) Math.tanh(1.2 * x[0]) + 0.2F * x[1];
            float tp = 0.4F * (float) Math.tanh(x[2]) - 0.2F * x[3];
            se += (y[0] - ty) * (y[0] - ty) + (y[1] - tp) * (y[1] - tp);
        }
        double rmseDeg = Math.sqrt(se / (2.0 * tests)) * NeuralFeatures.LABEL_SCALE;
        float recall = noiseTrain == 0 ? 1F : caught / (float) noiseTrain;
        float fdr = cleanTrain == 0 ? 0F : falseDrop / (float) cleanTrain;
        NeuralStats.phase = NeuralStats.Phase.IDLE;
        NeuralStats.phaseDetail = "";
        log.accept(String.format(Locale.ROOT,
                "Самотест: шума отброшено %.1f%% (цель ≥ 90%%), чистых потеряно %.1f%%, ошибка модели vs истина %.2f°. %s",
                recall * 100F, fdr * 100F, rmseDeg, recall >= 0.9F ? "ПРОЙДЕН" : "НЕ ПРОЙДЕН"));
    }
}
