package dev.features.combat.aura.neural;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;

public final class OnnxExporter {

    private static final int IR_VERSION = 8;
    private static final int OPSET = 13;
    private static final int TENSOR_FLOAT = 1;

    private OnnxExporter() {
    }

    public static volatile float[] sigmaProfile = NeuralRotation.defaultSigma();

    public static void export(NeuralNet net, Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Files.write(path, toBytes(net));
    }

    public static byte[] toBytes(NeuralNet net) {
        Pb graph = new Pb();
        int layers = net.layers();

        String prev = "input";
        for (int l = 0; l < layers; l++) {
            String gemmOut = (l == layers - 1) ? "output" : "z" + l;
            Pb gemm = new Pb();
            gemm.string(1, prev);
            gemm.string(1, "W" + l);
            gemm.string(1, "B" + l);
            gemm.string(2, gemmOut);
            gemm.string(3, "gemm" + l);
            gemm.string(4, "Gemm");
            Pb transB = new Pb();
            transB.string(1, "transB");
            transB.varint(3, 1);
            transB.varint(20, 2);
            gemm.message(5, transB);
            graph.message(1, gemm);
            prev = gemmOut;

            if (l < layers - 1) {
                Pb act = new Pb();
                act.string(1, prev);
                act.string(2, "a" + l);
                act.string(3, "tanh" + l);
                act.string(4, "Tanh");
                graph.message(1, act);
                prev = "a" + l;
            }
        }
        graph.string(2, "ruhtles_aura_net");

        for (int l = 0; l < layers; l++) {
            int in = net.dims[l], out = net.dims[l + 1];
            float[] w = net.w[l].clone();
            float[] bias = net.b[l].clone();
            if (l == 0) {
                for (int j = 0; j < out; j++) {
                    float acc = bias[j];
                    for (int i = 0; i < in; i++) {
                        float wi = w[j * in + i] / net.std[i];
                        acc -= wi * net.mean[i];
                        w[j * in + i] = wi;
                    }
                    bias[j] = acc;
                }
            }
            graph.message(5, tensor("W" + l, new long[]{out, in}, w));
            graph.message(5, tensor("B" + l, new long[]{out}, bias));
        }

        graph.message(11, valueInfo("input", net.inputSize()));
        graph.message(12, valueInfo("output", net.outputSize()));

        Pb model = new Pb();
        model.varint(1, IR_VERSION);
        model.string(2, "ruhtles");
        model.message(7, graph);
        Pb opset = new Pb();
        opset.string(1, "");
        opset.varint(2, OPSET);
        model.message(8, opset);
        model.message(14, meta("features", String.valueOf(NeuralFeatures.VERSION)));
        model.message(14, meta("kind", NeuralFeatures.MODEL_KIND));
        model.message(14, meta("base", NeuralFeatures.encodeBase(NeuralFeatures.baseParams)));
        model.message(14, meta("sigma", NeuralRotation.encodeSigma(sigmaProfile)));
        model.message(14, meta("label_scale", String.valueOf(NeuralFeatures.LABEL_SCALE)));
        return model.bytes();
    }

    private static Pb meta(String key, String value) {
        Pb p = new Pb();
        p.string(1, key);
        p.string(2, value);
        return p;
    }

    private static Pb tensor(String name, long[] dims, float[] data) {
        Pb t = new Pb();
        for (long d : dims) t.varint(1, d);
        t.varint(2, TENSOR_FLOAT);
        t.string(8, name);
        ByteBuffer bb = ByteBuffer.allocate(data.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : data) bb.putFloat(v);
        t.bytes(9, bb.array());
        return t;
    }

    private static Pb valueInfo(String name, long width) {
        Pb dimBatch = new Pb();
        dimBatch.varint(1, 1);
        Pb dimW = new Pb();
        dimW.varint(1, width);
        Pb shape = new Pb();
        shape.message(1, dimBatch);
        shape.message(1, dimW);
        Pb tensorType = new Pb();
        tensorType.varint(1, TENSOR_FLOAT);
        tensorType.message(2, shape);
        Pb type = new Pb();
        type.message(1, tensorType);
        Pb info = new Pb();
        info.string(1, name);
        info.message(2, type);
        return info;
    }

    private static final class Pb {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        byte[] bytes() {
            return out.toByteArray();
        }

        private void rawVarint(long v) {
            while ((v & ~0x7FL) != 0) {
                out.write((int) ((v & 0x7F) | 0x80));
                v >>>= 7;
            }
            out.write((int) v);
        }

        void varint(int field, long v) {
            rawVarint(((long) field << 3));
            rawVarint(v);
        }

        void bytes(int field, byte[] data) {
            rawVarint(((long) field << 3) | 2);
            rawVarint(data.length);
            out.write(data, 0, data.length);
        }

        void string(int field, String s) {
            bytes(field, s.getBytes(StandardCharsets.UTF_8));
        }

        void message(int field, Pb m) {
            bytes(field, m.bytes());
        }
    }
}
