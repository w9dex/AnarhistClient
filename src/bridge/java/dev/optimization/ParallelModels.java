package dev.optimization;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.features.misc.Optimization;
import dev.mixin.optimization.entity.PartAccess;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class ParallelModels {
    public static final int WORTH_IT = 24;
    private static final int FLOATS_PER_VERTEX = 8;
    private static final Map<ModelPart, ModelPart[]> CHILDREN = new IdentityHashMap<>();
    private static final Map<ModelPart, ModelPart.Cube[]> CUBES = new IdentityHashMap<>();
    private static final List<Job> JOBS = new ArrayList<>();
    private static int used;

    public static final class Job {
        final List<ModelPart.Cube[]> cubes = new ArrayList<>();
        final List<Matrix4f> poses = new ArrayList<>();
        final List<Matrix3f> normals = new ArrayList<>();
        float[] built = new float[0];
        int vertices;
        int parts;
        int light;
        int overlay;
        int color;

        void reset() {
            parts = 0;
            vertices = 0;
        }

        void add(ModelPart.Cube[] partCubes, PoseStack.Pose pose) {
            if (parts == poses.size()) {
                cubes.add(partCubes);
                poses.add(new Matrix4f(pose.pose()));
                normals.add(new Matrix3f(pose.normal()));
            } else {
                cubes.set(parts, partCubes);
                poses.get(parts).set(pose.pose());
                normals.get(parts).set(pose.normal());
            }
            parts++;
            for (ModelPart.Cube cube : partCubes) {
                for (ModelPart.Polygon polygon : cube.polygons) vertices += polygon.vertices().length;
            }
        }
    }

    private ParallelModels() {
    }

    public static boolean wanted(int submits) {
        return submits >= WORTH_IT && Workers.COUNT >= 2 && Optimization.running() && !Optimization.slowFarAnimation();
    }

    public static void begin() {
        used = 0;
    }

    public static Job snapshot(Model<?> model, PoseStack.Pose start, int light, int overlay, int color) {
        Job job;
        if (used < JOBS.size()) job = JOBS.get(used);
        else JOBS.add(job = new Job());
        used++;
        job.reset();
        job.light = light;
        job.overlay = overlay;
        job.color = color;
        PoseStack stack = new PoseStack();
        stack.last().set(start);
        walk(model.root(), stack, job);
        return job;
    }

    public static Throwable build() {
        int count = used;
        return Workers.run(count, index -> transform(JOBS.get(index)));
    }

    public static void emit(Job job, VertexConsumer target) {
        float[] f = job.built;
        for (int vertex = 0; vertex < job.vertices; vertex++) {
            int o = vertex * FLOATS_PER_VERTEX;
            target.addVertex(f[o], f[o + 1], f[o + 2], job.color, f[o + 3], f[o + 4], job.overlay, job.light, f[o + 5], f[o + 6], f[o + 7]);
        }
    }

    private static void walk(ModelPart part, PoseStack stack, Job job) {
        if (!part.visible) return;
        PartAccess access = (PartAccess) (Object) part;
        ModelPart[] children = CHILDREN.computeIfAbsent(part, key -> ((PartAccess) (Object) key).ruhtles$children().values().toArray(new ModelPart[0]));
        ModelPart.Cube[] cubes = CUBES.computeIfAbsent(part, key -> access.ruhtles$cubes().toArray(new ModelPart.Cube[0]));
        if (cubes.length == 0 && children.length == 0) return;
        stack.pushPose();
        stack.translate(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F);
        if (part.xRot != 0 || part.yRot != 0 || part.zRot != 0) stack.rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
        if (part.xScale != 1 || part.yScale != 1 || part.zScale != 1) stack.scale(part.xScale, part.yScale, part.zScale);
        if (!part.skipDraw && cubes.length > 0) job.add(cubes, stack.last());
        for (ModelPart child : children) walk(child, stack, job);
        stack.popPose();
    }

    private static void transform(Job job) {
        int needed = job.vertices * FLOATS_PER_VERTEX;
        if (job.built.length < needed) job.built = new float[needed];
        float[] out = job.built;
        Vector3f scratch = new Vector3f();
        int o = 0;
        for (int part = 0; part < job.parts; part++) {
            Matrix4f pose = job.poses.get(part);
            Matrix3f normal = job.normals.get(part);
            for (ModelPart.Cube cube : job.cubes.get(part)) {
                for (ModelPart.Polygon polygon : cube.polygons) {
                    Vector3fc n = normal.transform(polygon.normal(), scratch).normalize();
                    float nx = n.x();
                    float ny = n.y();
                    float nz = n.z();
                    for (ModelPart.Vertex vertex : polygon.vertices()) {
                        pose.transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), scratch);
                        out[o] = scratch.x;
                        out[o + 1] = scratch.y;
                        out[o + 2] = scratch.z;
                        out[o + 3] = vertex.u();
                        out[o + 4] = vertex.v();
                        out[o + 5] = nx;
                        out[o + 6] = ny;
                        out[o + 7] = nz;
                        o += FLOATS_PER_VERTEX;
                    }
                }
            }
        }
    }
}
