package dev.features.combat.aura.neural;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static org.lwjgl.opencl.CL10.*;
import static org.lwjgl.system.MemoryUtil.NULL;

final class GpuCompute implements AutoCloseable {

    private static final int TS = 16;
    private static final int WG = 64;

    private static final String SRC = """
            #define TS 16
            __kernel void gemm(__global const float* A, __global const float* B, __global float* C,
                               const int M, const int N, const int K, const int ta, const int tb,
                               const int lda, const int ldb) {
                __local float As[TS][TS];
                __local float Bs[TS][TS];
                const int row = get_global_id(1);
                const int col = get_global_id(0);
                const int lr = get_local_id(1), lc = get_local_id(0);
                float acc = 0.0f;
                for (int t = 0; t < K; t += TS) {
                    int ak = t + lc;
                    As[lr][lc] = (row < M && ak < K) ? (ta ? A[ak * lda + row] : A[row * lda + ak]) : 0.0f;
                    int bk = t + lr;
                    Bs[lr][lc] = (bk < K && col < N) ? (tb ? B[col * ldb + bk] : B[bk * ldb + col]) : 0.0f;
                    barrier(CLK_LOCAL_MEM_FENCE);
                    for (int k = 0; k < TS; k++) acc += As[lr][k] * Bs[k][lc];
                    barrier(CLK_LOCAL_MEM_FENCE);
                }
                if (row < M && col < N) C[row * N + col] = acc;
            }
            __kernel void bias_act(__global float* Z, __global const float* b, const int M, const int N, const int act) {
                int i = get_global_id(0);
                if (i >= M * N) return;
                float v = Z[i] + b[i % N];
                Z[i] = act ? tanh(v) : v;
            }
            __kernel void tanh_back(__global float* d, __global const float* a, const int n) {
                int i = get_global_id(0);
                if (i >= n) return;
                float y = a[i];
                d[i] *= (1.0f - y * y);
            }
            __kernel void col_sum(__global const float* d, __global float* g, const int M, const int N) {
                int n = get_global_id(0);
                if (n >= N) return;
                float s = 0.0f;
                for (int m = 0; m < M; m++) s += d[m * N + n];
                g[n] = s;
            }
            __kernel void gather(__global const float* xn, __global const float* tg, __global const int* order,
                                 const int start, const int M, const int S, const int L,
                                 __global float* xb, __global float* tb) {
                int q = get_global_id(0);
                if (q >= M) return;
                int i = order[start + q];
                for (int k = 0; k < S; k++) xb[q * S + k] = xn[i * S + k];
                for (int k = 0; k < L; k++) tb[q * L + k] = tg[i * L + k];
            }
            __kernel void loss_grad(__global const float* y, __global const float* tb, __global const int* order,
                                    const int start, const int M, const int L, const float hub, const float thresh,
                                    __global float* sampleLoss, __global float* stepLoss, __global float* dz) {
                int q = get_global_id(0);
                if (q >= M) return;
                float l = 0.0f;
                for (int k = 0; k < L; k++) {
                    float e = y[q * L + k] - tb[q * L + k];
                    float a = fabs(e);
                    l += (a <= hub) ? 0.5f * e * e : hub * (a - 0.5f * hub);
                }
                sampleLoss[order[start + q]] = l;
                stepLoss[q] = l;
                int act = (l <= thresh);
                for (int k = 0; k < L; k++) {
                    float e = y[q * L + k] - tb[q * L + k];
                    dz[q * L + k] = act ? clamp(e, -hub, hub) : 0.0f;
                }
            }
            __kernel void stats(__global const float* stepLoss, const int M, const float thresh,
                                __global float* activeOut, __global float* acc) {
                __local float ls[256];
                __local int ac[256];
                int t = get_local_id(0);
                float s = 0.0f;
                int a = 0;
                for (int q = t; q < M; q += 256) {
                    float l = stepLoss[q];
                    s += l;
                    a += (l <= thresh) ? 1 : 0;
                }
                ls[t] = s;
                ac[t] = a;
                barrier(CLK_LOCAL_MEM_FENCE);
                for (int o = 128; o > 0; o >>= 1) {
                    if (t < o) { ls[t] += ls[t + o]; ac[t] += ac[t + o]; }
                    barrier(CLK_LOCAL_MEM_FENCE);
                }
                if (t == 0) {
                    activeOut[0] = (float) ac[0];
                    acc[0] += ls[0];
                    acc[1] += (float) M;
                }
            }
            __kernel void adam(__global float* w, __global const float* g, __global float* m, __global float* v,
                               const int n, const float lr, const float c1, const float c2, const float wd,
                               __global const float* activeCnt) {
                int i = get_global_id(0);
                if (i >= n) return;
                float cnt = fmax(1.0f, activeCnt[0]);
                float gr = g[i] / cnt + wd * w[i];
                float mm = 0.9f * m[i] + 0.1f * gr;
                float vv = 0.999f * v[i] + 0.001f * gr * gr;
                m[i] = mm;
                v[i] = vv;
                w[i] -= lr * (mm / c1) / (sqrt(vv / c2) + 1e-8f);
            }
            """;

    final String deviceName;
    volatile boolean failed;

    private long context, queue, program;
    private long kGemm, kBiasAct, kTanhBack, kColSum, kGather, kLossGrad, kStats, kAdam;
    private final PointerBuffer gws = MemoryUtil.memAllocPointer(2);
    private final PointerBuffer lws = MemoryUtil.memAllocPointer(2);
    private boolean closed;

    private GpuCompute(String deviceName) {
        this.deviceName = deviceName;
    }

    static GpuCompute create(Consumer<String> log) {
        GpuCompute g = null;
        try {
            g = open(log);
            if (g == null) return null;
            if (!g.selfCheck()) {
                log.accept("GPU: самопроверка вычислений не сошлась с CPU (" + g.deviceName + ")");
                g.close();
                return null;
            }
            return g;
        } catch (Throwable t) {
            if (g != null) g.close();
            log.accept("GPU недоступен: " + describe(t));
            return null;
        }
    }

    static String describe(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) c = c.getCause();
        String s = c.getClass().getSimpleName();
        return c.getMessage() == null ? s : s + ": " + c.getMessage();
    }

    private static void chk(int err, String what) {
        if (err != CL_SUCCESS) throw new IllegalStateException(what + " (OpenCL " + err + ")");
    }

    private static GpuCompute open(Consumer<String> log) {
        long bestDev = 0, bestPlatform = 0;
        double bestScore = -1;
        String bestName = "";
        try (MemoryStack st = MemoryStack.stackPush()) {
            IntBuffer cnt = st.mallocInt(1);
            int e = clGetPlatformIDs(null, cnt);
            if (e != CL_SUCCESS || cnt.get(0) == 0) {
                log.accept("GPU: платформ OpenCL не найдено (драйвер видеокарты без OpenCL)");
                return null;
            }
            PointerBuffer platforms = st.mallocPointer(cnt.get(0));
            chk(clGetPlatformIDs(platforms, (IntBuffer) null), "clGetPlatformIDs");
            for (int p = 0; p < platforms.capacity(); p++) {
                long platform = platforms.get(p);
                if (clGetDeviceIDs(platform, CL_DEVICE_TYPE_GPU, null, cnt) != CL_SUCCESS || cnt.get(0) == 0) continue;
                PointerBuffer devs = st.mallocPointer(cnt.get(0));
                if (clGetDeviceIDs(platform, CL_DEVICE_TYPE_GPU, devs, (IntBuffer) null) != CL_SUCCESS) continue;
                for (int d = 0; d < devs.capacity(); d++) {
                    long dev = devs.get(d);
                    if (infoInt(st, dev, CL_DEVICE_AVAILABLE) == 0 || infoInt(st, dev, CL_DEVICE_COMPILER_AVAILABLE) == 0) continue;
                    if (infoLong(st, dev, CL_DEVICE_GLOBAL_MEM_SIZE) < (512L << 20)) continue;
                    if (infoSize(st, dev, CL_DEVICE_MAX_WORK_GROUP_SIZE) < 256) continue;
                    if (infoLong(st, dev, CL_DEVICE_LOCAL_MEM_SIZE) < 8192) continue;
                    double score = (double) infoInt(st, dev, CL_DEVICE_MAX_COMPUTE_UNITS) * Math.max(1, infoInt(st, dev, CL_DEVICE_MAX_CLOCK_FREQUENCY));
                    if (score > bestScore) {
                        bestScore = score;
                        bestDev = dev;
                        bestPlatform = platform;
                        bestName = infoString(st, dev, CL_DEVICE_NAME).trim();
                    }
                }
            }
            if (bestDev == 0) {
                log.accept("GPU: подходящего устройства OpenCL не найдено");
                return null;
            }
            GpuCompute g = new GpuCompute(bestName);
            try {
                IntBuffer err = st.mallocInt(1);
                PointerBuffer props = st.mallocPointer(3);
                props.put(CL_CONTEXT_PLATFORM).put(bestPlatform).put(0L).flip();
                g.context = clCreateContext(props, bestDev, null, NULL, err);
                chk(err.get(0), "clCreateContext");
                g.queue = clCreateCommandQueue(g.context, bestDev, 0, err);
                chk(err.get(0), "clCreateCommandQueue");
                g.program = clCreateProgramWithSource(g.context, SRC, err);
                chk(err.get(0), "clCreateProgramWithSource");
                int be = clBuildProgram(g.program, bestDev, "", null, NULL);
                if (be != CL_SUCCESS) {
                    PointerBuffer len = st.mallocPointer(1);
                    clGetProgramBuildInfo(g.program, bestDev, CL_PROGRAM_BUILD_LOG, (ByteBuffer) null, len);
                    ByteBuffer buf = st.malloc((int) Math.max(1, len.get(0)));
                    clGetProgramBuildInfo(g.program, bestDev, CL_PROGRAM_BUILD_LOG, buf, null);
                    throw new IllegalStateException("не скомпилировались ядра: " + MemoryUtil.memUTF8(buf, Math.max(0, buf.remaining() - 1)));
                }
                g.kGemm = g.kernel("gemm", err);
                g.kBiasAct = g.kernel("bias_act", err);
                g.kTanhBack = g.kernel("tanh_back", err);
                g.kColSum = g.kernel("col_sum", err);
                g.kGather = g.kernel("gather", err);
                g.kLossGrad = g.kernel("loss_grad", err);
                g.kStats = g.kernel("stats", err);
                g.kAdam = g.kernel("adam", err);
            } catch (Throwable t) {
                g.close();
                throw t;
            }
            return g;
        }
    }

    private long kernel(String name, IntBuffer err) {
        long k = clCreateKernel(program, name, err);
        chk(err.get(0), "clCreateKernel " + name);
        return k;
    }

    private static int infoInt(MemoryStack st, long dev, int param) {
        IntBuffer b = st.mallocInt(1);
        return clGetDeviceInfo(dev, param, b, null) == CL_SUCCESS ? b.get(0) : 0;
    }

    private static long infoLong(MemoryStack st, long dev, int param) {
        LongBuffer b = st.mallocLong(1);
        return clGetDeviceInfo(dev, param, b, null) == CL_SUCCESS ? b.get(0) : 0;
    }

    private static long infoSize(MemoryStack st, long dev, int param) {
        PointerBuffer b = st.mallocPointer(1);
        return clGetDeviceInfo(dev, param, b, null) == CL_SUCCESS ? b.get(0) : 0;
    }

    private static String infoString(MemoryStack st, long dev, int param) {
        PointerBuffer len = st.mallocPointer(1);
        if (clGetDeviceInfo(dev, param, (ByteBuffer) null, len) != CL_SUCCESS) return "?";
        ByteBuffer b = st.malloc((int) len.get(0));
        if (clGetDeviceInfo(dev, param, b, null) != CL_SUCCESS) return "?";
        return MemoryUtil.memUTF8(b, Math.max(0, b.remaining() - 1));
    }

    private long buffer(long floats) {
        try (MemoryStack st = MemoryStack.stackPush()) {
            IntBuffer err = st.mallocInt(1);
            long b = clCreateBuffer(context, CL_MEM_READ_WRITE, Math.max(4L, floats * 4L), err);
            chk(err.get(0), "clCreateBuffer");
            return b;
        }
    }

    private void upload(long buf, float[] a, int len) {
        FloatBuffer fb = MemoryUtil.memAllocFloat(Math.max(1, len));
        try {
            fb.put(a, 0, len).flip();
            chk(clEnqueueWriteBuffer(queue, buf, true, 0, fb, null, null), "write");
        } finally {
            MemoryUtil.memFree(fb);
        }
    }

    private void download(long buf, float[] a, int len) {
        FloatBuffer fb = MemoryUtil.memAllocFloat(Math.max(1, len));
        try {
            chk(clEnqueueReadBuffer(queue, buf, true, 0, fb, null, null), "read");
            fb.get(a, 0, len);
        } finally {
            MemoryUtil.memFree(fb);
        }
    }

    private void arg(long k, int i, Object v) {
        int e;
        if (v instanceof Long l) e = clSetKernelArg1p(k, i, l);
        else if (v instanceof Integer n) e = clSetKernelArg1i(k, i, n);
        else e = clSetKernelArg1f(k, i, (Float) v);
        chk(e, "clSetKernelArg");
    }

    private void launch1(long k, int global, Object... args) {
        for (int i = 0; i < args.length; i++) arg(k, i, args[i]);
        gws.put(0, ((global + WG - 1) / WG) * (long) WG);
        lws.put(0, WG);
        chk(clEnqueueNDRangeKernel(queue, k, 1, null, gws, lws, null, null), "enqueue");
    }

    private void gemm(long a, long b, long c, int m, int n, int kk, boolean ta, boolean tb, int lda, int ldb) {
        arg(kGemm, 0, a);
        arg(kGemm, 1, b);
        arg(kGemm, 2, c);
        arg(kGemm, 3, m);
        arg(kGemm, 4, n);
        arg(kGemm, 5, kk);
        arg(kGemm, 6, ta ? 1 : 0);
        arg(kGemm, 7, tb ? 1 : 0);
        arg(kGemm, 8, lda);
        arg(kGemm, 9, ldb);
        gws.put(0, ((n + TS - 1) / TS) * (long) TS).put(1, ((m + TS - 1) / TS) * (long) TS);
        lws.put(0, TS).put(1, TS);
        chk(clEnqueueNDRangeKernel(queue, kGemm, 2, null, gws, lws, null, null), "enqueue gemm");
    }

    private boolean selfCheck() {
        final int M = 37, N = 41, K = 53;
        float[] a = new float[M * K], b = new float[N * K];
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < a.length; i++) a[i] = r.nextFloat() - 0.5F;
        for (int i = 0; i < b.length; i++) b[i] = r.nextFloat() - 0.5F;
        long ba = buffer(a.length), bb = buffer(b.length), bc = buffer(Math.max((long) M * N, (long) K * K));
        try {
            upload(ba, a, a.length);
            upload(bb, b, b.length);
            gemm(ba, bb, bc, M, N, K, false, true, K, K);
            float[] c = new float[M * N];
            download(bc, c, c.length);
            for (int m = 0; m < M; m++) {
                for (int n = 0; n < N; n++) {
                    float s = 0F;
                    for (int k = 0; k < K; k++) s += a[m * K + k] * b[n * K + k];
                    if (!(Math.abs(s - c[m * N + n]) < 1e-3F)) return false;
                }
            }
            gemm(ba, ba, bc, K, K, M, true, false, K, K);
            float[] c2 = new float[K * K];
            download(bc, c2, c2.length);
            for (int p = 0; p < K; p += 7) {
                for (int q = 0; q < K; q += 5) {
                    float s = 0F;
                    for (int m = 0; m < M; m++) s += a[m * K + p] * a[m * K + q];
                    if (!(Math.abs(s - c2[p * K + q]) < 1e-3F)) return false;
                }
            }
            return true;
        } finally {
            clReleaseMemObject(ba);
            clReleaseMemObject(bb);
            clReleaseMemObject(bc);
        }
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        for (long k : new long[]{kGemm, kBiasAct, kTanhBack, kColSum, kGather, kLossGrad, kStats, kAdam}) {
            if (k != 0) clReleaseKernel(k);
        }
        if (program != 0) clReleaseProgram(program);
        if (queue != 0) clReleaseCommandQueue(queue);
        if (context != 0) clReleaseContext(context);
        MemoryUtil.memFree(gws);
        MemoryUtil.memFree(lws);
    }

    final class Session implements AutoCloseable {
        private final NeuralNet net;
        private final int[] dims;
        private final int layers;
        private final int n, batch, S, L;
        private final long xn, tg, orderBuf, sampleLoss, stepLoss, activeOut, acc, xb, tb;
        private final long[] W, B, mW, vW, mB, vB, gW, gB, A, dZ;
        private int t;
        private final List<Long> all = new ArrayList<>();

        Session(NeuralNet net, float[] xnHost, float[] tgHost, int n, int batch, int inSize, int outSize) {
            this.net = net;
            this.dims = net.dims;
            this.layers = net.layers();
            this.n = n;
            this.batch = batch;
            this.S = inSize;
            this.L = outSize;
            xn = mem(n * (long) S);
            tg = mem(n * (long) L);
            orderBuf = mem(n);
            sampleLoss = mem(n);
            stepLoss = mem(batch);
            activeOut = mem(1);
            acc = mem(2);
            xb = mem(batch * (long) S);
            tb = mem(batch * (long) L);
            W = new long[layers];
            B = new long[layers];
            mW = new long[layers];
            vW = new long[layers];
            mB = new long[layers];
            vB = new long[layers];
            gW = new long[layers];
            gB = new long[layers];
            A = new long[layers + 1];
            dZ = new long[layers + 1];
            A[0] = xb;
            for (int l = 0; l < layers; l++) {
                int wl = dims[l] * dims[l + 1];
                W[l] = mem(wl);
                B[l] = mem(dims[l + 1]);
                mW[l] = zeros(wl);
                vW[l] = zeros(wl);
                mB[l] = zeros(dims[l + 1]);
                vB[l] = zeros(dims[l + 1]);
                gW[l] = mem(wl);
                gB[l] = mem(dims[l + 1]);
                A[l + 1] = mem(batch * (long) dims[l + 1]);
                dZ[l + 1] = mem(batch * (long) dims[l + 1]);
                upload(W[l], net.w[l], wl);
                upload(B[l], net.b[l], dims[l + 1]);
            }
            upload(xn, xnHost, n * S);
            upload(tg, tgHost, n * L);
        }

        private long mem(long floats) {
            long b = buffer(floats);
            all.add(b);
            return b;
        }

        private long zeros(int floats) {
            long b = mem(floats);
            upload(b, new float[floats], floats);
            return b;
        }

        double epoch(int[] order, int m, int[] idx, float lr, float thresh, float huber, float[] lossOut) {
            IntBuffer ob = MemoryUtil.memAllocInt(Math.max(1, m));
            try {
                ob.put(order, 0, m).flip();
                chk(clEnqueueWriteBuffer(queue, orderBuf, true, 0, ob, null, null), "write order");
            } finally {
                MemoryUtil.memFree(ob);
            }
            upload(acc, new float[2], 2);
            for (int s = 0; s < m; s += batch) {
                int M = Math.min(batch, m - s);
                launch1(kGather, M, xn, tg, orderBuf, s, M, S, L, xb, tb);
                for (int l = 0; l < layers; l++) {
                    int in = dims[l], out = dims[l + 1];
                    gemm(A[l], W[l], A[l + 1], M, out, in, false, true, in, in);
                    launch1(kBiasAct, M * out, A[l + 1], B[l], M, out, l == layers - 1 ? 0 : 1);
                }
                launch1(kLossGrad, M, A[layers], tb, orderBuf, s, M, L, huber, thresh, sampleLoss, stepLoss, dZ[layers]);
                arg(kStats, 0, stepLoss);
                arg(kStats, 1, M);
                arg(kStats, 2, thresh);
                arg(kStats, 3, activeOut);
                arg(kStats, 4, acc);
                gws.put(0, 256);
                lws.put(0, 256);
                chk(clEnqueueNDRangeKernel(queue, kStats, 1, null, gws, lws, null, null), "enqueue stats");
                for (int l = layers - 1; l >= 0; l--) {
                    int in = dims[l], out = dims[l + 1];
                    gemm(dZ[l + 1], A[l], gW[l], out, in, M, true, false, out, in);
                    launch1(kColSum, out, dZ[l + 1], gB[l], M, out);
                    if (l > 0) {
                        gemm(dZ[l + 1], W[l], dZ[l], M, in, out, false, false, out, in);
                        launch1(kTanhBack, M * in, dZ[l], A[l], M * in);
                    }
                }
                t++;
                float c1 = 1F - (float) Math.pow(0.9, t), c2 = 1F - (float) Math.pow(0.999, t);
                for (int l = 0; l < layers; l++) {
                    launch1(kAdam, dims[l] * dims[l + 1], W[l], gW[l], mW[l], vW[l], dims[l] * dims[l + 1], lr, c1, c2, 1e-5F, activeOut);
                    launch1(kAdam, dims[l + 1], B[l], gB[l], mB[l], vB[l], dims[l + 1], lr, c1, c2, 0F, activeOut);
                }
            }
            float[] accHost = new float[2];
            download(acc, accHost, 2);
            float[] sl = new float[n];
            download(sampleLoss, sl, n);
            for (int i : idx) lossOut[i] = sl[i];
            for (int l = 0; l < layers; l++) {
                download(W[l], net.w[l], net.w[l].length);
                download(B[l], net.b[l], net.b[l].length);
            }
            for (float v : net.w[layers - 1]) if (!Float.isFinite(v)) throw new IllegalStateException("веса на GPU разошлись (NaN)");
            return accHost[0] / Math.max(1F, accHost[1]);
        }

        @Override
        public void close() {
            try {
                clFinish(queue);
            } catch (Throwable ignored) {
            }
            for (long b : all) clReleaseMemObject(b);
            all.clear();
        }
    }

    Session session(NeuralNet net, float[] xn, float[] tg, int n, int batch, int inSize, int outSize) {
        return new Session(net, xn, tg, n, batch, inSize, outSize);
    }

    String summary() {
        return String.format(Locale.ROOT, "%s (OpenCL)", deviceName);
    }
}
