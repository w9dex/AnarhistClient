package dev.features.combat.aura.neural;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class OnnxSession {

    private static final long[] SHAPE = {1, NeuralFeatures.SIZE};

    private static final Object LOCK = new Object();
    private static OrtEnvironment env;
    private static OrtSession session;
    private static String inputName;
    private static volatile boolean ready;
    private static volatile String lastError = "";
    private static volatile String modelName = "";
    private static volatile boolean manuallyUnloaded;

    private static final FloatBuffer inBuf = ByteBuffer.allocateDirect(NeuralFeatures.SIZE * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();

    private static volatile float lastInferenceMicros;

    private OnnxSession() {
    }

    public static boolean isReady() {
        return ready;
    }

    public static boolean isManuallyUnloaded() {
        return manuallyUnloaded;
    }

    public static String lastError() {
        return lastError;
    }

    public static String modelName() {
        return modelName;
    }

    public static float lastInferenceMicros() {
        return lastInferenceMicros;
    }

    private static OrtSession open(Path path) throws Exception {
        if (env == null) env = OrtEnvironment.getEnvironment("ruhtles");
        try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(1);
            opts.setInterOpNumThreads(1);
            opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            return env.createSession(path.toString(), opts);
        }
    }

    private static void checkModel(OrtSession s) throws Exception {
        String kind = s.getMetadata().getCustomMetadata().get("kind");
        if (!NeuralFeatures.MODEL_KIND.equals(kind)) {
            throw new IllegalStateException("старая модель (" + kind + "): переобучите .neural train");
        }
        NeuralFeatures.baseParams = NeuralFeatures.decodeBase(s.getMetadata().getCustomMetadata().get("base"));
        NeuralRotation.setSigma(NeuralRotation.decodeSigma(s.getMetadata().getCustomMetadata().get("sigma")));
        String version = s.getMetadata().getCustomMetadata().get("features");
        if (!String.valueOf(NeuralFeatures.VERSION).equals(version)) {
            throw new IllegalStateException("версия признаков модели " + version + " != " + NeuralFeatures.VERSION);
        }
    }

    public static boolean load(Path path) {
        synchronized (LOCK) {
            manuallyUnloaded = false;
            try {
                if (!Files.exists(path)) {
                    fail("нет файла " + path);
                    return false;
                }
                OrtSession fresh = open(path);
                try {
                    checkModel(fresh);
                } catch (Exception e) {
                    fresh.close();
                    throw e;
                }
                OrtSession old = session;
                session = fresh;
                inputName = fresh.getInputNames().iterator().next();
                modelName = path.getFileName().toString();
                lastError = "";
                ready = true;
                if (old != null) old.close();
                return true;
            } catch (Throwable t) {
                fail(t.getClass().getSimpleName() + ": " + t.getMessage());
                return false;
            }
        }
    }

    private static void fail(String msg) {
        lastError = msg;
        ready = false;
    }

    public static void unload() {
        synchronized (LOCK) {
            manuallyUnloaded = true;
            ready = false;
            try {
                if (session != null) session.close();
            } catch (Throwable ignored) {
            }
            session = null;
            modelName = "";
        }
    }

    public static boolean run(float[] in, float[] out) {
        if (!ready) return false;
        synchronized (LOCK) {
            if (session == null) return false;
            long t0 = System.nanoTime();
            try {
                inBuf.clear();
                inBuf.put(in, 0, NeuralFeatures.SIZE);
                inBuf.rewind();
                try (OnnxTensor tensor = OnnxTensor.createTensor(env, inBuf, SHAPE);
                     OrtSession.Result res = session.run(Map.of(inputName, tensor))) {
                    OnnxTensor o = (OnnxTensor) res.get(0);
                    FloatBuffer fb = o.getFloatBuffer();
                    out[0] = fb.get(0);
                    out[1] = fb.get(1);
                }
            } catch (Throwable t) {
                fail(t.getClass().getSimpleName() + ": " + t.getMessage());
                return false;
            }
            float micros = (System.nanoTime() - t0) / 1000F;
            lastInferenceMicros = lastInferenceMicros * 0.9F + micros * 0.1F;
            return true;
        }
    }

    public static float verify(NeuralNet net, Path onnxFile, int samples) {
        synchronized (LOCK) {
            OrtSession s = null;
            try {
                s = open(onnxFile);
                checkModel(s);
                String name = s.getInputNames().iterator().next();
                java.util.Random rnd = new java.util.Random(12345);
                float[] x = new float[net.inputSize()];
                float[] ref = new float[net.outputSize()];
                float maxDiff = 0F;
                for (int n = 0; n < samples; n++) {
                    for (int i = 0; i < x.length; i++) {
                        x[i] = net.mean[i] + (float) rnd.nextGaussian() * net.std[i];
                    }
                    net.forward(x, ref);
                    FloatBuffer fb = ByteBuffer.allocateDirect(x.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
                    fb.put(x).rewind();
                    try (OnnxTensor t = OnnxTensor.createTensor(env, fb, new long[]{1, x.length});
                         OrtSession.Result r = s.run(Map.of(name, t))) {
                        FloatBuffer o = ((OnnxTensor) r.get(0)).getFloatBuffer();
                        for (int k = 0; k < ref.length; k++) {
                            maxDiff = Math.max(maxDiff, Math.abs(o.get(k) - ref[k]));
                        }
                    }
                }
                return maxDiff;
            } catch (Throwable t) {
                lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
                return Float.NaN;
            } finally {
                try {
                    if (s != null) s.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
