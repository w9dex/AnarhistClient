package dev.gfx.world;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import com.mojang.renderpearl.api.textures.FilterMode;
import dev.features.visuals.world.SeasonGrade;
import dev.gfx.canvas.Pipelines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;

public final class SeasonWater {
    private static final Identifier MASK_ID = Identifier.fromNamespaceAndPath("ruhtles", "textures/effect/season_water_depth.png");
    private static final MaskTexture MASK_TEXTURE = new MaskTexture();
    private static final Matrix4f MASK_PROJECTION = new Matrix4f();
    private static final Vector4f CLIP = new Vector4f();
    private static final Vector4f ZERO = new Vector4f();
    private static final int[] QUAD = { 0, 1, 3, 0, 3, 2 };
    private static TextureTarget mask;
    private static boolean maskClear;
    private static List<Span> frameSpans = List.of();
    private static final int REFRESH_TICKS = 400;
    private static final double WAVE_RANGE = 46;
    private static final int WAVE_CELLS = 2;
    private static final double MASK_LIFT = 0.3;
    private static final int EMPTY_REFRESH_TICKS = 600;
    private static List<Span> cachedSpans = new ArrayList<>();
    private static List<FlowFace> cachedFlow = new ArrayList<>();
    private static List<Impact> cachedImpacts = new ArrayList<>();
    private static long cachedSignature;
    private static boolean cacheDirty = true;
    private static ByteBuffer maskGeometry;
    private static RenderType water;
    private static long lastPrune = Long.MIN_VALUE;
    private static java.lang.ref.WeakReference<ClientLevel> previousLevel = new java.lang.ref.WeakReference<>(null);
    private static final Long2ObjectOpenHashMap<SurfaceSection> surfaceSections = new Long2ObjectOpenHashMap<>();
    private record Span(int startX, int endX, float height, int z) {}
    private static final double FLOW_TOP_BIAS = 0.009;
    private static final double FLOW_SIDE_BIAS = 0.006;
    private static final Direction[] SIDES = { Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST };
    private static final int STILL_WATER = 0xFFFF8080;
    private record FlowFace(Vec3 a, Vec3 b, Vec3 c, Vec3 d, boolean vertical, int material) {}
    private record Impact(Vec3 surface, boolean pool, int drop) {}
    private record SurfaceSection(List<Span> spans, List<FlowFace> flow, List<Impact> impacts, long refreshTick) {}

    private SeasonWater() {}

    public static void submit(World3D world) {
        frameSpans = List.of();
        var mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != previousLevel.get()) {
            previousLevel = new java.lang.ref.WeakReference<>(level);
            surfaceSections.clear();
            lastPrune = Long.MIN_VALUE;
            cacheDirty = true;
        }
        if (level == null || !SeasonGrade.sceneryActive() || mc.gameRenderer.mainCamera().getFluidInCamera() != FogType.NONE) return;
        if (water == null) {
            water = RenderType.create("ruhtles_season_water", RenderSetup.builder(Pipelines.SEASON_WATER)
                .withTexture("WorldSampler", WorldFx.PARAMS, () -> RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .sortOnUpload().createRenderSetup());
        }
        var camera = world.camera();
        long tick = level.getGameTime();
        int budget = 26;
        long signature = 0;
        boolean rescanned = false;
        var sections = mc.levelRenderer.visibleSections();
        for (var section : sections) {
            BlockPos origin = section.getRenderOrigin();
            long key = section.getSectionNode();
            SurfaceSection entry = surfaceSections.get(key);
            int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
            if (!level.hasChunk(cx, cz)) continue;
            if (entry == null || budget > 0 && tick >= entry.refreshTick()) {
                int sectionIndex = level.getSectionIndex(origin.getY());
                var chunk = level.getChunk(cx, cz);
                if (sectionIndex < 0 || sectionIndex >= chunk.getSections().length) continue;
                var data = chunk.getSection(sectionIndex);
                if (!data.maybeHas(state -> state.getFluidState().is(FluidTags.WATER))) {
                    entry = new SurfaceSection(List.of(), List.of(), List.of(), tick + EMPTY_REFRESH_TICKS + (key & 63));
                } else {
                    if (budget-- <= 0) continue;
                    entry = scan(level, origin, tick + REFRESH_TICKS + (key & 63));
                }
                surfaceSections.put(key, entry);
                rescanned = true;
            }
            if (!entry.spans().isEmpty() || !entry.flow().isEmpty() || !entry.impacts().isEmpty()) signature = signature * 31 + key;
        }
        if (cacheDirty || rescanned || signature != cachedSignature) rebuildCache(level, sections);
        cachedSignature = signature;
        List<Span> visible = cachedSpans;
        List<FlowFace> flowing = cachedFlow;
        List<Impact> impacts = cachedImpacts;
        if (lastPrune == Long.MIN_VALUE || tick < lastPrune || tick - lastPrune >= 120) {
            lastPrune = tick;
            surfaceSections.long2ObjectEntrySet().removeIf(entry -> tick - entry.getValue().refreshTick() > 180
                || !level.hasChunk(SectionPos.x(entry.getLongKey()), SectionPos.z(entry.getLongKey())));
        }
        if (visible.isEmpty() && flowing.isEmpty()) return;
        frameSpans = visible;

        world.submitAfterTerrain(water, (pose, buffer) -> {
            for (Span span : visible) {
                float y = (float) (span.height + 0.002 - camera.y);
                float z0 = (float) (span.z - camera.z);
                double nearestX = Math.clamp(camera.x, span.startX, span.endX) - camera.x;
                double nearestZ = Math.clamp(camera.z, span.z, span.z + 1) - camera.z;
                if (nearestX * nearestX + nearestZ * nearestZ > WAVE_RANGE * WAVE_RANGE) {
                    stillQuad(buffer, pose, (float) (span.startX - camera.x), (float) (span.endX - camera.x), y, z0, 1);
                    continue;
                }
                float cell = 1f / WAVE_CELLS;
                for (int step = 0; step < (span.endX - span.startX) * WAVE_CELLS; step++) {
                    float x0 = (float) (span.startX + step * cell - camera.x);
                    for (int row = 0; row < WAVE_CELLS; row++) stillQuad(buffer, pose, x0, x0 + cell, y, z0 + row * cell, cell);
                }
            }
            for (FlowFace face : flowing) {
                putFlowVertex(buffer, pose, camera, face.a, face.material);
                putFlowVertex(buffer, pose, camera, face.b, face.material);
                putFlowVertex(buffer, pose, camera, face.c, face.material);
                putFlowVertex(buffer, pose, camera, face.d, face.material);
            }
        });
        if (!impacts.isEmpty()) drawImpacts(level, world, impacts, tick);
    }

    private static void rebuildCache(ClientLevel level, Iterable<? extends net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection> sections) {
        List<Span> spans = new ArrayList<>();
        List<FlowFace> flow = new ArrayList<>();
        List<Impact> impacts = new ArrayList<>();
        for (var section : sections) {
            SurfaceSection entry = surfaceSections.get(section.getSectionNode());
            if (entry == null) continue;
            spans.addAll(entry.spans());
            flow.addAll(entry.flow());
            impacts.addAll(entry.impacts());
        }
        cachedSpans = spans;
        cachedFlow = flow;
        cachedImpacts = impacts;
        cacheDirty = false;
    }

    private static void stillQuad(VertexConsumer buffer, PoseStack.Pose pose, float x0, float x1, float y, float z0, float depth) {
        float z1 = z0 + depth;
        buffer.addVertex(pose, x0, y, z0).setColor(STILL_WATER);
        buffer.addVertex(pose, x0, y, z1).setColor(STILL_WATER);
        buffer.addVertex(pose, x1, y, z1).setColor(STILL_WATER);
        buffer.addVertex(pose, x1, y, z0).setColor(STILL_WATER);
    }

    private static void putFlowVertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, Vec3 point, int material) {
        buffer.addVertex(pose, (float) (point.x - camera.x), (float) (point.y - camera.y),
            (float) (point.z - camera.z)).setColor(material);
    }

    public static void prepareMask(RenderTarget scene) {
        if (scene == null || !scene.hasDepth()) return;
        var textures = Minecraft.getInstance().getTextureManager();
        if (mask == null) {
            mask = new TextureTarget("ruhtles seasonal water depth", scene.width, scene.height, GpuFormat.R16_FLOAT,
                scene.getDepthTexture().getFormat());
            maskClear = false;
        } else if (mask.width != scene.width || mask.height != scene.height) {
            mask.resize(scene.width, scene.height);
            maskClear = false;
        }
        MASK_TEXTURE.pointAt(mask);
        if (textures.getTexture(MASK_ID) != MASK_TEXTURE) textures.register(MASK_ID, MASK_TEXTURE);
    }

    public static void drawMask(RenderTarget scene) {
        if (mask == null) return;
        if (!SeasonGrade.sceneryActive() || frameSpans.isEmpty() || !scene.hasDepth()) {
            if (!maskClear) {
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(mask.getColorTexture(), ZERO);
                maskClear = true;
            }
            return;
        }
        if (mask.width != scene.width || mask.height != scene.height) prepareMask(scene);
        maskClear = false;
        mask.copyDepthFrom(scene);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var mc = Minecraft.getInstance();
        Projector.levelMatrix(mc.gameRenderer.mainCamera(), MASK_PROJECTION);
        var camera = Projector.cameraPos();
        int vertexCount = frameSpans.size() * QUAD.length;
        int bytes = vertexCount * 7 * Float.BYTES;
        if (maskGeometry == null || maskGeometry.capacity() < bytes) {
            if (maskGeometry != null) MemoryUtil.memFree(maskGeometry);
            maskGeometry = MemoryUtil.memAlloc(Math.max(bytes, 1 << 16));
        }
        ByteBuffer geometry = maskGeometry.clear();
        {
            for (Span span : frameSpans) {
                float y = (float) (span.height + MASK_LIFT - camera.y);
                for (int corner : QUAD) {
                    float x = (float) (((corner & 1) == 0 ? span.startX : span.endX) - camera.x);
                    float z = (float) (span.z + (corner >> 1) - camera.z);
                    MASK_PROJECTION.transform(CLIP.set(x, y, z, 1));
                    geometry.putFloat(CLIP.x).putFloat(CLIP.y).putFloat(CLIP.z).putFloat(CLIP.w);
                    geometry.putFloat(x).putFloat(y).putFloat(z);
                }
            }
            var stream = encoder.transientMemory().uploadGpu(geometry.flip(), 16, GpuBuffer.USAGE_VERTEX);
            try (var pass = encoder.createRenderPass(() -> "ruhtles seasonal water geometry mask", mask.getColorTextureView(),
                Optional.of(ZERO), mask.getDepthTextureView(), OptionalDouble.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.SEASON_WATER_MASK));
                pass.setVertexBuffer(0, stream);
                pass.draw(vertexCount, 1, 0, 0);
            }
        }
    }

    private static final class MaskTexture extends AbstractTexture {
        private void pointAt(RenderTarget target) {
            texture = target.getColorTexture();
            textureView = target.getColorTextureView();
        }

        @Override
        public void close() {
            if (mask != null) mask.destroyBuffers();
            mask = null;
            texture = null;
            textureView = null;
        }
    }
    public static void invalidate(BlockPos pos) {
        surfaceSections.remove(SectionPos.of(pos).asLong());
        if ((pos.getY() & 15) == 0) surfaceSections.remove(SectionPos.of(pos.below()).asLong());
        for (Direction side : SIDES) {
            BlockPos adjacent = pos.relative(side);
            if ((pos.getX() >> 4) != (adjacent.getX() >> 4) || (pos.getZ() >> 4) != (adjacent.getZ() >> 4)) {
                surfaceSections.remove(SectionPos.of(adjacent).asLong());
            }
        }
    }

    private static SurfaceSection scan(ClientLevel level, BlockPos origin, long refreshTick) {
        List<Span> spans = new ArrayList<>();
        List<FlowFace> flow = new ArrayList<>();
        List<Impact> impacts = new ArrayList<>();
        var cursor = new BlockPos.MutableBlockPos();
        for (int y = origin.getY() + 15; y >= origin.getY(); y--) {
            for (int z = origin.getZ(); z < origin.getZ() + 16; z++) {
                int start = origin.getX();
                float previous = -9999;
                for (int x = origin.getX(); x <= origin.getX() + 16; x++) {
                    float height = -9999;
                    if (x < origin.getX() + 16) {
                        cursor.set(x, y, z);
                        var block = level.getBlockState(cursor);
                        var fluid = block.getFluidState();
                        if (fluid.is(FluidTags.WATER)) {
                            if (fluid.isSource()) {
                                height = WorldFx.surfaceAt(level, cursor);
                                if (height > -9000 && touchesFlowingWater(level, cursor)) {
                                    height = -9999;
                                    addFlowFaces(level, cursor, block, flow);
                                }
                            } else {
                                int before = flow.size();
                                addFlowFaces(level, cursor, block, flow);
                                if (flow.size() > before && falling(fluid)) addImpact(level, cursor, impacts);
                            }
                        }
                    }
                    if (height == previous) continue;
                    if (previous > -9000) spans.add(new Span(start, x, previous, z));
                    start = x;
                    previous = height;
                }
            }
        }
        return new SurfaceSection(spans, flow, impacts, refreshTick);
    }

    private static boolean falling(net.minecraft.world.level.material.FluidState fluid) {
        return fluid.is(FluidTags.WATER) && fluid.hasProperty(FlowingFluid.FALLING) && fluid.getValue(FlowingFluid.FALLING);
    }

    private static void addImpact(ClientLevel level, BlockPos pos, List<Impact> impacts) {
        BlockPos below = pos.below();
        var support = level.getBlockState(below);
        var fluid = support.getFluidState();
        if (falling(fluid)) return;
        boolean pool = fluid.is(FluidTags.WATER);
        if (!pool && !support.isFaceSturdy(level, below, Direction.UP)) return;
        int drop = 1;
        while (drop < 8 && falling(level.getFluidState(pos.above(drop)))) drop++;
        if (drop < 2) return;
        double y = pos.getY() + 0.033;
        if (pool) {
            y = Math.max(y, below.getY() + fluid.getOwnHeight() + 0.045);
            for (Direction side : SIDES) {
                var adjacent = level.getFluidState(pos.relative(side));
                if (adjacent.is(FluidTags.WATER) && !falling(adjacent)) {
                    y = Math.max(y, pos.getY() + adjacent.getOwnHeight() + 0.045);
                }
            }
        }
        impacts.add(new Impact(new Vec3(pos.getX() + 0.5, y, pos.getZ() + 0.5), pool, drop));
    }

    private static void drawImpacts(ClientLevel level, World3D world, List<Impact> impacts, long tick) {
        var frustum = Minecraft.getInstance().gameRenderer.mainCamera().getCullFrustum();
        var mesh = world.mesh(World3D.Layer.TRANSLUCENT);
        Vec3 camera = world.camera();
        double time = (Math.floorMod(tick, 1200) + Projector.partialTicks(0)) * 0.05;
        for (Impact impact : impacts) {
            Vec3 center = impact.surface;
            if (frustum != null && !frustum.isVisible(new net.minecraft.world.phys.AABB(center, center).inflate(1.35))) continue;
            double seed = center.x * 0.67 + center.z * 0.39;
            boolean near = center.distanceToSqr(camera) < 28 * 28;
            double power = Math.min(1.0, 0.44 + impact.drop * 0.083);
            if (impact.pool) for (int i = 0; i < 2; i++) {
                double phase = unit(time * 1.25 + seed + i * 0.5);
                float opacity = (float) (Math.sin(Math.PI * phase) * (1 - phase) * power);
                JapanFx.ring(mesh, center, 0.39 + phase * (0.57 + power * 0.53),
                    0.034 + (1 - phase) * 0.106, dev.lib.Color.withAlpha(0xFFDBF5FE, opacity * 0.88f), near ? 20 : 10);
            }
            int count = near ? 11 : 5;
            for (int i = 0; i < count; i++) {
                double phase = unit(time * 1.8 + seed + i * 0.618034);
                double angle = seed + i * 2.399963;
                double vx = Math.cos(angle) * (0.37 + (i % 4) * 0.19) * power;
                double vz = Math.sin(angle) * (0.37 + (i % 4) * 0.19) * power;
                double height = (0.25 + (i % 3) * 0.12) * power;
                Vec3 tip = center.add(vx * phase, phase * (1 - phase) * height * 4, vz * phase);
                if (level.getBlockState(BlockPos.containing(tip)).isSolidRender()) continue;
                double back = Math.max(0, phase - 0.12);
                Vec3 trail = center.add(vx * back, back * (1 - back) * height * 4, vz * back);
                float alpha = (float) (Math.sin(Math.PI * phase) * (1 - phase) * 0.77);
                JapanFx.streak(mesh, camera, tip, trail, 0.011 + power * 0.013,
                    dev.lib.Color.withAlpha(0xFFDAF7FF, alpha), 0);
            }
        }
        mesh.submit();
    }

    private static double unit(double number) {
        return number - Math.floor(number);
    }

    private static boolean touchesFlowingWater(ClientLevel level, BlockPos pos) {
        var below = level.getFluidState(pos.below());
        if (below.is(FluidTags.WATER) && !below.isSource()) return true;
        for (Direction side : SIDES) {
            var adjacent = level.getFluidState(pos.relative(side));
            if (adjacent.is(FluidTags.WATER) && !adjacent.isSource()) return true;
        }
        return false;
    }

    private static void addFlowFaces(ClientLevel level, BlockPos pos,
                                     net.minecraft.world.level.block.state.BlockState block, List<FlowFace> flow) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        var fluid = block.getFluidState();
        var above = level.getBlockState(pos.above());
        float own = above.getFluidState().is(FluidTags.WATER) ? 1 : fluid.getOwnHeight();
        boolean top = FluidRenderer.shouldRenderFace(fluid, block, Direction.UP, above.getFluidState())
            && !above.isFaceSturdy(level, pos.above(), Direction.DOWN);
        float north = top ? fluidHeight(level, pos.north()) : own;
        float south = top ? fluidHeight(level, pos.south()) : own;
        float west = top ? fluidHeight(level, pos.west()) : own;
        float east = top ? fluidHeight(level, pos.east()) : own;
        double nw = y + cornerHeight(level, pos.north().west(), own, north, west);
        double sw = y + cornerHeight(level, pos.south().west(), own, south, west);
        double se = y + cornerHeight(level, pos.south().east(), own, south, east);
        double ne = y + cornerHeight(level, pos.north().east(), own, north, east);
        if (top) {
            Vec3 current = fluid.getFlow(level, pos);
            int material = 0xFFFF0000 | flowChannel(current.x) << 8 | flowChannel(current.z);
            flow.add(new FlowFace(new Vec3(x, nw + FLOW_TOP_BIAS, z), new Vec3(x, sw + FLOW_TOP_BIAS, z + 1),
                new Vec3(x + 1, se + FLOW_TOP_BIAS, z + 1), new Vec3(x + 1, ne + FLOW_TOP_BIAS, z), false, material));
        }
        for (Direction side : SIDES) {
            BlockPos adjacent = pos.relative(side);
            var neighbor = level.getBlockState(adjacent);
            if (!FluidRenderer.shouldRenderFace(fluid, block, side, neighbor.getFluidState())
                || neighbor.isFaceSturdy(level, adjacent, side.getOpposite())) continue;
            switch (side) {
                case NORTH -> addFlowSide(flow, x, z - FLOW_SIDE_BIAS, nw, x + 1, z - FLOW_SIDE_BIAS, ne, y);
                case SOUTH -> addFlowSide(flow, x + 1, z + 1 + FLOW_SIDE_BIAS, se, x, z + 1 + FLOW_SIDE_BIAS, sw, y);
                case WEST -> addFlowSide(flow, x - FLOW_SIDE_BIAS, z + 1, sw, x - FLOW_SIDE_BIAS, z, nw, y);
                case EAST -> addFlowSide(flow, x + 1 + FLOW_SIDE_BIAS, z, ne, x + 1 + FLOW_SIDE_BIAS, z + 1, se, y);
            }
        }
    }

    private static int flowChannel(double speed) {
        return 128 + (int) Math.round(127 * Math.clamp(speed, -1, 1));
    }

    private static void addFlowSide(List<FlowFace> flow, double x0, double z0, double y0,
                                    double x1, double z1, double y1, int bottom) {
        flow.add(new FlowFace(new Vec3(x0, y0, z0), new Vec3(x1, y1, z1),
            new Vec3(x1, bottom, z1), new Vec3(x0, bottom, z0), true, 0xFF008080));
    }

    private static float fluidHeight(ClientLevel level, BlockPos pos) {
        var block = level.getBlockState(pos);
        var fluid = block.getFluidState();
        if (!fluid.is(FluidTags.WATER)) return block.isSolid() ? -1 : 0;
        return level.getFluidState(pos.above()).is(FluidTags.WATER) ? 1 : fluid.getOwnHeight();
    }

    private static float cornerHeight(ClientLevel level, BlockPos diagonal, float own, float a, float b) {
        if (own >= 1 || a >= 1 || b >= 1) return 1;
        float d = a > 0 || b > 0 ? fluidHeight(level, diagonal) : -1;
        if (d >= 1) return 1;
        int wa = heightWeight(a), wb = heightWeight(b), wd = heightWeight(d), wc = heightWeight(own);
        return (a * wa + b * wb + d * wd + own * wc) / (wa + wb + wd + wc);
    }

    private static int heightWeight(float height) {
        return height >= 0.8f ? 10 : height >= 0 ? 1 : 0;
    }
}
