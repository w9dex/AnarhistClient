package dev.features.combat.aura.neural;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class NeuralDataset {

    public static final int MAGIC = 0x4E445331;
    public static final int LABELS = 2;
    public static final int RECORD_FLOATS = NeuralFeatures.SIZE + LABELS + 1;
    public static final int HEADER_BYTES = 4 * 5;

    public float[] x;
    public float[] y;
    public byte[] cont;
    public int[] session;
    public int n;

    public NeuralDataset(int capacity) {
        x = new float[capacity * NeuralFeatures.SIZE];
        y = new float[capacity * LABELS];
        cont = new byte[capacity];
        session = new int[capacity];
    }

    private void ensure(int need) {
        if (need <= cont.length) return;
        int cap = Math.max(need, cont.length * 2);
        x = java.util.Arrays.copyOf(x, cap * NeuralFeatures.SIZE);
        y = java.util.Arrays.copyOf(y, cap * LABELS);
        cont = java.util.Arrays.copyOf(cont, cap);
        session = java.util.Arrays.copyOf(session, cap);
    }

    public void add(float[] features, float ly, float lp, boolean continuous, int sessionId) {
        ensure(n + 1);
        System.arraycopy(features, 0, x, n * NeuralFeatures.SIZE, NeuralFeatures.SIZE);
        y[n * LABELS] = ly;
        y[n * LABELS + 1] = lp;
        cont[n] = (byte) (continuous ? 1 : 0);
        session[n] = sessionId;
        n++;
    }

    public NeuralDataset filter(boolean[] keep) {
        int count = 0;
        for (int i = 0; i < n; i++) if (keep[i]) count++;
        NeuralDataset out = new NeuralDataset(Math.max(count, 1));
        int prevKept = -2;
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            ensureOut(out, out.n + 1);
            System.arraycopy(x, i * NeuralFeatures.SIZE, out.x, out.n * NeuralFeatures.SIZE, NeuralFeatures.SIZE);
            out.y[out.n * LABELS] = y[i * LABELS];
            out.y[out.n * LABELS + 1] = y[i * LABELS + 1];
            out.cont[out.n] = (byte) ((cont[i] == 1 && prevKept == i - 1) ? 1 : 0);
            out.session[out.n] = session[i];
            out.n++;
            prevKept = i;
        }
        return out;
    }

    private static void ensureOut(NeuralDataset d, int need) {
        d.ensure(need);
    }

    public static Writer openWriter(Path file, float sensitivity) throws IOException {
        return new Writer(file, sensitivity);
    }

    public static final class Writer implements Closeable {
        private final DataOutputStream out;
        private long bytes = HEADER_BYTES;

        Writer(Path file, float sensitivity) throws IOException {
            Files.createDirectories(file.getParent());
            out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file), 1 << 16));
            out.writeInt(MAGIC);
            out.writeInt(NeuralFeatures.VERSION);
            out.writeInt(NeuralFeatures.SIZE);
            out.writeInt(LABELS);
            out.writeFloat(sensitivity);
        }

        public void write(float[] features, float ly, float lp, boolean continuous) throws IOException {
            for (int i = 0; i < NeuralFeatures.SIZE; i++) out.writeFloat(features[i]);
            out.writeFloat(ly);
            out.writeFloat(lp);
            out.writeFloat(continuous ? 1F : 0F);
            bytes += RECORD_FLOATS * 4L;
        }

        public long bytes() {
            return bytes;
        }

        public void flush() throws IOException {
            out.flush();
        }

        @Override
        public void close() throws IOException {
            out.close();
        }
    }

    public static boolean read(Path file, NeuralDataset into, int sessionId) {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16))) {
            if (in.readInt() != MAGIC) return false;
            if (in.readInt() != NeuralFeatures.VERSION) return false;
            if (in.readInt() != NeuralFeatures.SIZE) return false;
            if (in.readInt() != LABELS) return false;
            in.readFloat();
            float[] f = new float[NeuralFeatures.SIZE];
            while (true) {
                try {
                    for (int i = 0; i < f.length; i++) f[i] = in.readFloat();
                    float ly = in.readFloat();
                    float lp = in.readFloat();
                    float c = in.readFloat();
                    into.add(f, ly, lp, c > 0.5F, sessionId);
                } catch (EOFException eof) {
                    break;
                }
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static NeuralDataset readDir(Path dir, int[] filesLoaded) {
        NeuralDataset ds = new NeuralDataset(1 << 14);
        List<Path> files = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".bin")).sorted().forEach(files::add);
        } catch (IOException ignored) {
        }
        int id = 0;
        int ok = 0;
        for (Path p : files) {
            if (read(p, ds, id++)) ok++;
        }
        if (filesLoaded != null && filesLoaded.length > 0) filesLoaded[0] = ok;
        return ds;
    }

    public static void write(NeuralDataset ds, Path file, float sensitivity) throws IOException {
        try (Writer w = openWriter(file, sensitivity)) {
            float[] f = new float[NeuralFeatures.SIZE];
            for (int i = 0; i < ds.n; i++) {
                System.arraycopy(ds.x, i * NeuralFeatures.SIZE, f, 0, NeuralFeatures.SIZE);
                w.write(f, ds.y[i * LABELS], ds.y[i * LABELS + 1], ds.cont[i] == 1);
            }
        }
    }
}
