package dev.features.combat.aura.neural;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

public final class NeuralNet {

    private static final int MAGIC = 0x4E4E5731;

    public final int[] dims;
    public final float[][] w;
    public final float[][] b;
    public final float[] mean;
    public final float[] std;

    public NeuralNet(int... dims) {
        this.dims = dims.clone();
        int layers = dims.length - 1;
        w = new float[layers][];
        b = new float[layers][];
        for (int l = 0; l < layers; l++) {
            w[l] = new float[dims[l + 1] * dims[l]];
            b[l] = new float[dims[l + 1]];
        }
        mean = new float[dims[0]];
        std = new float[dims[0]];
        java.util.Arrays.fill(std, 1F);
    }

    public int layers() {
        return dims.length - 1;
    }

    public int inputSize() {
        return dims[0];
    }

    public int outputSize() {
        return dims[dims.length - 1];
    }

    public void randomInit(long seed) {
        Random rnd = new Random(seed);
        for (int l = 0; l < layers(); l++) {
            float limit = (float) Math.sqrt(6.0 / (dims[l] + dims[l + 1]));
            for (int i = 0; i < w[l].length; i++) w[l][i] = (rnd.nextFloat() * 2F - 1F) * limit;
            java.util.Arrays.fill(b[l], 0F);
        }
    }

    public NeuralNet copy() {
        NeuralNet n = new NeuralNet(dims);
        for (int l = 0; l < layers(); l++) {
            System.arraycopy(w[l], 0, n.w[l], 0, w[l].length);
            System.arraycopy(b[l], 0, n.b[l], 0, b[l].length);
        }
        System.arraycopy(mean, 0, n.mean, 0, mean.length);
        System.arraycopy(std, 0, n.std, 0, std.length);
        return n;
    }

    public float normalized(float raw, int i) {
        float v = (raw - mean[i]) / std[i];
        if (v > 10F) return 10F;
        if (v < -10F) return -10F;
        return v;
    }

    public void forward(float[] x, float[] out) {
        float[] a = new float[dims[0]];
        for (int i = 0; i < a.length; i++) a[i] = normalized(x[i], i);
        for (int l = 0; l < layers(); l++) {
            int in = dims[l], o = dims[l + 1];
            float[] z = new float[o];
            float[] wl = w[l];
            for (int j = 0; j < o; j++) {
                float s = b[l][j];
                int base = j * in;
                for (int i = 0; i < in; i++) s += wl[base + i] * a[i];
                z[j] = (l == layers() - 1) ? s : (float) Math.tanh(s);
            }
            a = z;
        }
        System.arraycopy(a, 0, out, 0, outputSize());
    }

    public void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(path)))) {
            out.writeInt(MAGIC);
            out.writeInt(NeuralFeatures.VERSION);
            out.writeInt(dims.length);
            for (int d : dims) out.writeInt(d);
            for (float v : mean) out.writeFloat(v);
            for (float v : std) out.writeFloat(v);
            for (int l = 0; l < layers(); l++) {
                for (float v : w[l]) out.writeFloat(v);
                for (float v : b[l]) out.writeFloat(v);
            }
        }
    }

    public static NeuralNet load(Path path) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
            if (in.readInt() != MAGIC) throw new IOException("bad magic");
            int version = in.readInt();
            if (version != NeuralFeatures.VERSION) throw new IOException("feature version mismatch: " + version);
            int n = in.readInt();
            int[] dims = new int[n];
            for (int i = 0; i < n; i++) dims[i] = in.readInt();
            NeuralNet net = new NeuralNet(dims);
            for (int i = 0; i < net.mean.length; i++) net.mean[i] = in.readFloat();
            for (int i = 0; i < net.std.length; i++) net.std[i] = in.readFloat();
            for (int l = 0; l < net.layers(); l++) {
                for (int i = 0; i < net.w[l].length; i++) net.w[l][i] = in.readFloat();
                for (int i = 0; i < net.b[l].length; i++) net.b[l][i] = in.readFloat();
            }
            return net;
        }
    }
}
