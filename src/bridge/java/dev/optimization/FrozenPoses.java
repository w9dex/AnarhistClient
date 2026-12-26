package dev.optimization;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class FrozenPoses {
    private static final Map<Object, List<Capture>> BY_STATE = new WeakHashMap<>();
    private static final Map<Object, Boolean> SPAWNER_MOBS = new WeakHashMap<>();
    private static long frame;

    private static final class Capture {
        final Object model;
        final RenderType type;
        final int ordinal;
        final Recorder recorded = new Recorder();
        long tick = Long.MIN_VALUE;
        long usedFrame = -1;
        float x;
        float y;
        float z;

        Capture(Object model, RenderType type, int ordinal) {
            this.model = model;
            this.type = type;
            this.ordinal = ordinal;
        }
    }

    private FrozenPoses() {
    }

    public static void newFrame() {
        frame++;
    }

    public static void spawnerMob(Object state) {
        SPAWNER_MOBS.put(state, Boolean.TRUE);
    }

    public static @Nullable Object capture(ModelFeatureRenderer.Submit<?> submit, Matrix4f pose) {
        if (submit.sheetedDecalPose() != null || submit.uvMapping() != null || !(submit.state() instanceof EntityRenderState)) return null;
        double distanceSq = pose.m30() * pose.m30() + pose.m31() * pose.m31() + pose.m32() * pose.m32();
        boolean far = SPAWNER_MOBS.containsKey(submit.state()) ? Far.spawnerReplay(distanceSq) : Far.animation(distanceSq);
        if (!far || Minecraft.getInstance().level == null) return null;
        List<Capture> captures = BY_STATE.computeIfAbsent(submit.state(), state -> new ArrayList<>(4));
        int ordinal = 0;
        for (Capture capture : captures) {
            if (capture.model == submit.model() && capture.type == submit.renderType() && capture.usedFrame == frame) ordinal++;
        }
        for (Capture capture : captures) {
            if (capture.model == submit.model() && capture.type == submit.renderType() && capture.ordinal == ordinal) {
                capture.usedFrame = frame;
                return capture;
            }
        }
        captures.removeIf(old -> old.usedFrame < frame - 1);
        Capture fresh = new Capture(submit.model(), submit.renderType(), ordinal);
        fresh.usedFrame = frame;
        captures.add(fresh);
        return fresh;
    }

    public static boolean fresh(Object handle) {
        Capture capture = (Capture) handle;
        return capture.tick == Minecraft.getInstance().level.getGameTime();
    }

    public static VertexConsumer record(Object handle, Matrix4f pose) {
        Capture capture = (Capture) handle;
        capture.recorded.clear();
        capture.tick = Minecraft.getInstance().level.getGameTime();
        capture.x = pose.m30();
        capture.y = pose.m31();
        capture.z = pose.m32();
        return capture.recorded;
    }

    public static void replay(Object handle, Matrix4f pose, VertexConsumer target) {
        Capture capture = (Capture) handle;
        capture.recorded.replay(target, pose.m30() - capture.x, pose.m31() - capture.y, pose.m32() - capture.z);
    }

    private static final class Recorder implements VertexConsumer {
        private static final int HAS_COLOR = 1;
        private static final int HAS_UV = 2;
        private static final int HAS_UV1 = 4;
        private static final int HAS_UV2 = 8;
        private static final int HAS_NORMAL = 16;
        private static final int FLOATS = 8;
        private static final int INTS = 4;

        private final FloatArrayList floats = new FloatArrayList();
        private final IntArrayList ints = new IntArrayList();
        private int vertices;

        void clear() {
            floats.clear();
            ints.clear();
            vertices = 0;
        }

        void replay(VertexConsumer target, float dx, float dy, float dz) {
            float[] f = floats.elements();
            int[] i = ints.elements();
            for (int vertex = 0; vertex < vertices; vertex++) {
                int fo = vertex * FLOATS;
                int io = vertex * INTS;
                int set = i[io + 3];
                VertexConsumer out = target.addVertex(f[fo] + dx, f[fo + 1] + dy, f[fo + 2] + dz);
                if ((set & HAS_COLOR) != 0) out.setColor(i[io]);
                if ((set & HAS_UV) != 0) out.setUv(f[fo + 3], f[fo + 4]);
                if ((set & HAS_UV1) != 0) out.setUv1(i[io + 1] & 0xFFFF, i[io + 1] >>> 16);
                if ((set & HAS_UV2) != 0) out.setUv2(i[io + 2] & 0xFFFF, i[io + 2] >>> 16);
                if ((set & HAS_NORMAL) != 0) out.setNormal(f[fo + 5], f[fo + 6], f[fo + 7]);
            }
        }

        private int intAt(int slot) {
            return (vertices - 1) * INTS + slot;
        }

        private int floatAt(int slot) {
            return (vertices - 1) * FLOATS + slot;
        }

        private void mark(int flag) {
            int at = intAt(3);
            ints.set(at, ints.getInt(at) | flag);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            floats.add(x);
            floats.add(y);
            floats.add(z);
            for (int k = 3; k < FLOATS; k++) floats.add(0);
            for (int k = 0; k < INTS; k++) ints.add(0);
            vertices++;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor((a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF);
        }

        @Override
        public VertexConsumer setColor(int color) {
            ints.set(intAt(0), color);
            mark(HAS_COLOR);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            floats.set(floatAt(3), u);
            floats.set(floatAt(4), v);
            mark(HAS_UV);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            ints.set(intAt(1), (u & 0xFFFF) | v << 16);
            mark(HAS_UV1);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            ints.set(intAt(2), (u & 0xFFFF) | v << 16);
            mark(HAS_UV2);
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            floats.set(floatAt(5), x);
            floats.set(floatAt(6), y);
            floats.set(floatAt(7), z);
            mark(HAS_NORMAL);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
