package dev.gfx.world;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.gfx.canvas.Pipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.Arrays;

public final class World3D {
    public enum Layer { SURFACE, TRANSLUCENT, FILL, GLOW, GLOW_XRAY }

    private static RenderType glow;
    private static RenderType glowXray;
    private static RenderType surface;
    private static RenderType translucent;

    private final PoseStack poseStack = new PoseStack();
    private SubmitNodeCollector collector;
    private Vec3 camera = Vec3.ZERO;

    public void begin(SubmitNodeCollector collector, Vec3 camera) {
        this.collector = collector;
        this.camera = camera;
    }

    public static void visibleColumns(it.unimi.dsi.fastutil.longs.LongSet columns) {
        columns.clear();
        for (var section : net.minecraft.client.Minecraft.getInstance().levelRenderer.visibleSections()) {
            var origin = section.getRenderOrigin();
            columns.add(net.minecraft.world.level.ChunkPos.pack(origin.getX() >> 4, origin.getZ() >> 4));
        }
    }

    public static void loadedColumns(net.minecraft.client.multiplayer.ClientLevel level, it.unimi.dsi.fastutil.longs.LongSet columns) {
        if (level.getChunkSource() instanceof ClientChunkColumns source) {
            columns.clear();
            source.ruhtles$appendLoadedColumns(columns);
            return;
        }
        visibleColumns(columns);
    }

    public Vec3 camera() {
        return camera;
    }

    private static RenderType glowType() {
        if (glow == null) {
            glow = RenderType.create("ruhtles_glow", RenderSetup.builder(Pipelines.GLOW).sortOnUpload().createRenderSetup());
        }
        return glow;
    }

    private static RenderType glowXrayType() {
        if (glowXray == null) {
            glowXray = RenderType.create("ruhtles_glow_xray", RenderSetup.builder(Pipelines.GLOW_XRAY).sortOnUpload().createRenderSetup());
        }
        return glowXray;
    }

    private static RenderType surfaceType() {
        if (surface == null) {
            surface = RenderType.create("ruhtles_surface", RenderSetup.builder(Pipelines.SURFACE).sortOnUpload().createRenderSetup());
        }
        return surface;
    }

    private static RenderType translucentType() {
        if (translucent == null) {
            translucent = RenderType.create("ruhtles_world_translucent", RenderSetup.builder(Pipelines.WORLD_TRANSLUCENT).sortOnUpload().createRenderSetup());
        }
        return translucent;
    }

    public void submitCustom(RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer) {
        if (collector == null) return;
        collector.submitCustomGeometry(poseStack, type, renderer);
    }

    public void submitAfterTerrain(RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer) {
        if (collector == null) return;
        if (collector instanceof net.minecraft.client.renderer.SubmitNodeStorage storage) {
            storage.order(0).afterTerrain.submit(new net.minecraft.client.renderer.feature.CustomFeatureRenderer.Submit(poseStack.last().copy(), type, renderer));
        } else {
            collector.submitCustomGeometry(poseStack, type, renderer);
        }
    }

    public Mesh mesh(Layer layer) {
        return new Mesh(layer);
    }

    public final class Mesh {
        private final Layer layer;
        private boolean afterTerrain;
        private float[] positions = new float[4 * 3 * 64];
        private int[] colors = new int[4 * 64];
        private int vertices;
        private boolean submitted;

        private Mesh(Layer layer) {
            this.layer = layer;
        }

        private void vertex(double x, double y, double z, int color) {
            if (submitted || vertices == colors.length) {
                int capacity = vertices == colors.length ? colors.length * 2 : colors.length;
                positions = Arrays.copyOf(positions, capacity * 3);
                colors = Arrays.copyOf(colors, capacity);
                submitted = false;
            }
            positions[vertices * 3] = (float) (x - camera.x);
            positions[vertices * 3 + 1] = (float) (y - camera.y);
            positions[vertices * 3 + 2] = (float) (z - camera.z);
            colors[vertices] = color;
            vertices++;
        }

        public Mesh quad(Vec3 a, int colorA, Vec3 b, int colorB, Vec3 c, int colorC, Vec3 d, int colorD) {
            vertex(a.x, a.y, a.z, colorA);
            vertex(b.x, b.y, b.z, colorB);
            vertex(c.x, c.y, c.z, colorC);
            vertex(d.x, d.y, d.z, colorD);
            return this;
        }

        public Mesh quad(double ax, double ay, double az, int colorA, double bx, double by, double bz, int colorB,
                         double cx, double cy, double cz, int colorC, double dx, double dy, double dz, int colorD) {
            vertex(ax, ay, az, colorA);
            vertex(bx, by, bz, colorB);
            vertex(cx, cy, cz, colorC);
            vertex(dx, dy, dz, colorD);
            return this;
        }

        public Mesh triangle(double ax, double ay, double az, int colorA, double bx, double by, double bz, int colorB,
                             double cx, double cy, double cz, int colorC) {
            vertex(ax, ay, az, colorA);
            vertex(bx, by, bz, colorB);
            vertex(cx, cy, cz, colorC);
            vertex(cx, cy, cz, colorC);
            return this;
        }

        public Mesh triangle(Vec3 a, int colorA, Vec3 b, int colorB, Vec3 c, int colorC) {
            return quad(a, colorA, b, colorB, c, colorC, c, colorC);
        }

        public Mesh afterTerrain() {
            afterTerrain = true;
            return this;
        }

        public boolean isEmpty() {
            return vertices == 0;
        }

        public void submit() {
            if (vertices == 0 || collector == null) return;
            // Submission is deferred. A later append copies the arrays before changing them.
            float[] p = positions;
            int[] c = colors;
            submitted = true;
            int count = vertices;
            RenderType type = switch (layer) {
                case GLOW -> glowType();
                case GLOW_XRAY -> glowXrayType();
                case SURFACE -> surfaceType();
                case TRANSLUCENT -> translucentType();
                case FILL -> RenderTypes.debugQuads();
            };
            SubmitNodeCollector.CustomGeometryRenderer renderer = (pose, buffer) -> {
                if ((pose.pose().properties() & Matrix4fc.PROPERTY_IDENTITY) != 0) {
                    for (int i = 0; i < count; i++) {
                        buffer.addVertex(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).setColor(c[i]);
                    }
                    return;
                }
                for (int i = 0; i < count; i++) {
                    buffer.addVertex(pose, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).setColor(c[i]);
                }
            };
            if (afterTerrain || layer == Layer.GLOW || layer == Layer.TRANSLUCENT) submitAfterTerrain(type, renderer);
            else collector.submitCustomGeometry(poseStack, type, renderer);
        }
    }
}
