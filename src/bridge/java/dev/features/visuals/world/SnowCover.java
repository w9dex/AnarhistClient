package dev.features.visuals.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import dev.gfx.canvas.Pipelines;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SnowCover {
    private static final float VISIBLE_CHANGE = 0.01f;
    private static final double WALK_REACH = 64;
    private static final int CELLS = 4;
    private static final float CELL = 1f / CELLS;
    private static final int MESH_PADDING = 9;
    private static final int SPAN = MESH_PADDING * 2 + 1;
    private static final int GRID = SPAN * CELLS + 1;

    private static final float DEPTH = 0.32f;
    private static final float DEPTH_NOISE = 0.07f;
    private static final float NOISE_EDGE = 2;
    private static final float TRODDEN_KEEP = 0.12f;
    private static final float RIM_HEIGHT = 0.09f;
    private static final float LIP = 0.65f;
    private static final float LIP_KEEP = 0.35f;
    private static final float DRIFT = 0.45f;
    private static final float DRIFT_REACH = 0.9f;
    private static final float WALL = 0.5f;
    private static final float SKIRT_ROUNDING = 0.7f;

    private static final float SINK = 0.35f;
    private static final float CORE = 0.45f;
    private static final float RIM_AT = 1.3f;
    private static final float RIM_WIDTH = 0.3f;
    private static final float RIM_STRENGTH = 0.8f;
    private static final float FOOT_RADIUS = 0.7f;
    private static final float MIN_FOOT = 0.28f;
    private static final float STEP = 0.125f;
    private static final double MAX_STRIDE = 2;
    private static final double ABOVE = 0.45;
    private static final double BELOW = 0.4;
    private static final int REFILL_TICKS = 2400;

    private static final int STRIDE = 9;
    private static final float NORMAL_SCALE = 30000;
    private static final int TILE = CELLS + 3;
    private static final float WRAP = 64;

    private static RenderType type;

    private record Track(float depth, float rim, int time) {}
    private final Long2ObjectOpenHashMap<Track> tracks = new Long2ObjectOpenHashMap<>();
    private final Map<Long, Integer> markedChunks = new HashMap<>();
    private record DetailMesh(float[] data, int[] colors, int originX, int originY, int originZ, int built) {}
    private final Map<Long, DetailMesh> details = new HashMap<>();
    private Map<Integer, double[]> lastFeet = new HashMap<>();
    private int tick;

    private final float[] base = new float[SPAN * SPAN];
    private final float[] skyLight = new float[SPAN * SPAN];
    private final float[] blockLight = new float[SPAN * SPAN];
    private final float[] gridTrodden = new float[GRID * GRID];
    private final float[] gridRim = new float[GRID * GRID];
    private final float[] tileHeight = new float[TILE * TILE];
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private float[] vertices = new float[STRIDE * 65536];
    private int[] colors = new int[65536];
    private int vertexCount;
    private int originX;
    private int originY;
    private int originZ;
    private record FarStrip(int from, int to, int z, float height, int light) {}
    private record FarSkirt(int x0, int z0, int x1, int z1, float bottom, float top, int light) {}
    private record FarChunk(AABB bounds, List<FarStrip> strips, List<FarSkirt> skirts) {}
    private static final int FAR_GRID = 18;
    private final float[] farGround = new float[FAR_GRID * FAR_GRID];
    private final int[] farLight = new int[FAR_GRID * FAR_GRID];
    private final Map<Long, FarChunk> distant = new HashMap<>();
    private final ArrayDeque<Long> pending = new ArrayDeque<>();
    private final Set<Long> queued = new HashSet<>();
    private final it.unimi.dsi.fastutil.longs.LongOpenHashSet loadedColumns = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();


    SnowCover() {
        clear();
    }

    void clear() {
        tracks.clear();
        markedChunks.clear();
        details.clear();
        lastFeet.clear();
        vertexCount = 0;
        distant.clear();
        pending.clear();
        queued.clear();

    }

    private static RenderType type() {
        if (type == null) type = RenderType.create("ruhtles_snow_cover", RenderSetup.builder(Pipelines.SNOW_COVER).createRenderSetup());
        return type;
    }

    void tick(ClientLevel level, Entity viewer) {
        tick++;
        Map<Integer, double[]> feet = new HashMap<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator()) continue;
            if (Math.abs(living.getX() - viewer.getX()) > WALK_REACH || Math.abs(living.getZ() - viewer.getZ()) > WALK_REACH) continue;
            walk(level, living, feet);
        }
        if (viewer instanceof LivingEntity living && !feet.containsKey(viewer.getId())) walk(level, living, feet);
        lastFeet = feet;
        updateDistant(level);

        if (tick % 20 == 0) {
            tracks.values().removeIf(track -> tick - track.time >= REFILL_TICKS);
            markedChunks.entrySet().removeIf(entry -> tick - entry.getValue() >= REFILL_TICKS);
            details.keySet().removeIf(key -> !markedChunks.containsKey(key));
        }
        int budget = 4;
        for (var entry : markedChunks.entrySet()) {
            long key = entry.getKey();
            int x = (int) (key >> 32), z = (int) key;
            if (!distant.containsKey(key) || !level.hasChunk(x, z)) continue;
            DetailMesh mesh = details.get(key);
            if (mesh != null && tick - mesh.built < (entry.getValue() + 8 >= tick ? 3 : 32)) continue;
            build(level, new BlockPos((x << 4) + 8, 0, (z << 4) + 8));
            details.put(key, new DetailMesh(Arrays.copyOf(vertices, vertexCount * STRIDE), Arrays.copyOf(colors, vertexCount),
                originX, originY, originZ, tick));
            if (--budget == 0) break;
        }
    }

    void invalidate(BlockPos position) {
        int x = position.getX() >> 4, z = position.getZ() >> 4;
        long key = chunkKey(x, z);
        details.remove(key);
        if (queued.add(key)) pending.addFirst(key);
    }

    private void updateDistant(ClientLevel level) {
        var renderer = Minecraft.getInstance().levelRenderer;
        if (tick <= 2 || tick % 6 == 0) {
            distant.keySet().removeIf(key -> !level.hasChunk((int) (key >> 32), (int) (long) key));
            for (var section : renderer.visibleSections()) {
                BlockPos origin = section.getRenderOrigin();
                queue(level, origin.getX() >> 4, origin.getZ() >> 4);
            }
            World3D.loadedColumns(level, loadedColumns);
            var columns = loadedColumns.iterator();
            while (columns.hasNext()) {
                long chunk = columns.nextLong();
                queue(level, net.minecraft.world.level.ChunkPos.getX(chunk), net.minecraft.world.level.ChunkPos.getZ(chunk));
            }
        }
        int budget = distant.isEmpty() ? 128 : 48;
        for (int i = 0; i < budget && !pending.isEmpty(); i++) {
            long key = pending.removeFirst();
            queued.remove(key);
            int x = (int) (key >> 32), z = (int) key;
            if (level.hasChunk(x, z)) distant.put(key, buildDistant(level, x << 4, z << 4));
        }
    }

    private void queue(ClientLevel level, int x, int z) {
        long key = chunkKey(x, z);
        if (level.hasChunk(x, z) && !distant.containsKey(key) && queued.add(key)) pending.addLast(key);
    }
    private FarChunk buildDistant(ClientLevel level, int x0, int z0) {
        for (int gridX = 0; gridX < FAR_GRID; gridX++) {
            for (int gridZ = 0; gridZ < FAR_GRID; gridZ++) {
                int index = gridX * FAR_GRID + gridZ;
                float ground = groundAt(level, x0 + gridX - 1, z0 + gridZ - 1);
                farGround[index] = ground;
                farLight[index] = Float.isNaN(ground) ? 0 : packedLight(level, x0 + gridX - 1, (int) Math.ceil(ground), z0 + gridZ - 1);
            }
        }
        List<FarStrip> strips = new ArrayList<>();
        List<FarSkirt> skirts = new ArrayList<>();
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int localZ = 0; localZ < 16; localZ++) {
            float height = Float.NaN;
            int light = 0;
            int from = 0;
            for (int localX = 0; localX <= 16; localX++) {
                int index = (localX + 1) * FAR_GRID + localZ + 1;
                float next = localX < 16 ? farGround[index] : Float.NaN;
                int nextLight = localX < 16 ? farLight[index] : 0;
                if (next == height && nextLight == light) continue;
                if (!Float.isNaN(height)) {
                    strips.add(new FarStrip(x0 + from, x0 + localX, z0 + localZ, height + DEPTH, light));
                    minY = Math.min(minY, height);
                    maxY = Math.max(maxY, height);
                }
                height = next;
                light = nextLight;
                from = localX;
            }
        }
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int index = (localX + 1) * FAR_GRID + localZ + 1;
                float ground = farGround[index];
                if (Float.isNaN(ground)) continue;
                int light = farLight[index];
                int x = x0 + localX, z = z0 + localZ;
                if (dropsTo(farGround[index + FAR_GRID], ground)) skirts.add(new FarSkirt(x + 1, z, x + 1, z + 1, ground, ground + DEPTH, light));
                if (dropsTo(farGround[index - FAR_GRID], ground)) skirts.add(new FarSkirt(x, z + 1, x, z, ground, ground + DEPTH, light));
                if (dropsTo(farGround[index + 1], ground)) skirts.add(new FarSkirt(x + 1, z + 1, x, z + 1, ground, ground + DEPTH, light));
                if (dropsTo(farGround[index - 1], ground)) skirts.add(new FarSkirt(x, z, x + 1, z, ground, ground + DEPTH, light));
            }
        }
        AABB box = strips.isEmpty() ? new AABB(x0, 0, z0, x0 + 16, 0, z0 + 16)
            : new AABB(x0, minY, z0, x0 + 16, maxY + 1, z0 + 16);
        return new FarChunk(box, strips, skirts);
    }

    private static boolean dropsTo(float neighbour, float ground) {
        return Float.isNaN(neighbour) || neighbour < ground - 0.01f;
    }

    private int packedLight(ClientLevel level, int blockX, int blockY, int blockZ) {
        cursor.set(blockX, blockY, blockZ);
        return level.getBrightness(LightLayer.SKY, cursor) * 17 << 16 | level.getBrightness(LightLayer.BLOCK, cursor) * 17 << 8;
    }

    private static long chunkKey(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    private void walk(ClientLevel level, LivingEntity entity, Map<Integer, double[]> feet) {
        double posX = entity.getX();
        double posZ = entity.getZ();
        feet.put(entity.getId(), new double[] { posX, posZ });
        float ground = groundAt(level, (int) Math.floor(posX), (int) Math.floor(posZ));
        if (Float.isNaN(ground)) return;
        double height = entity.getY() - ground;
        if (height > ABOVE || height < -BELOW) return;
        float radius = Math.max(MIN_FOOT, entity.getBbWidth() * FOOT_RADIUS);
        double[] last = lastFeet.get(entity.getId());
        if (last == null || Math.hypot(posX - last[0], posZ - last[1]) > MAX_STRIDE) {
            press(posX, posZ, radius);
            return;
        }
        double length = Math.hypot(posX - last[0], posZ - last[1]);
        int steps = (int) Math.ceil(length / STEP);
        for (int step = 1; step <= steps; step++) {
            double along = step / (double) steps;
            press(last[0] + (posX - last[0]) * along, last[1] + (posZ - last[1]) * along, radius);
        }
        if (steps == 0) press(posX, posZ, radius);
    }

    private void press(double centerX, double centerZ, float radius) {
        float reach = radius * (RIM_AT + RIM_WIDTH * 2);
        int fromX = (int) Math.floor((centerX - reach) * CELLS);
        int toX = (int) Math.floor((centerX + reach) * CELLS);
        int fromZ = (int) Math.floor((centerZ - reach) * CELLS);
        int toZ = (int) Math.floor((centerZ + reach) * CELLS);
        for (int cellX = fromX; cellX <= toX; cellX++) {
            for (int cellZ = fromZ; cellZ <= toZ; cellZ++) {
                double distance = Math.hypot((cellX + 0.5) * CELL - centerX, (cellZ + 0.5) * CELL - centerZ);
                float core = 1 - smoothstep(radius * CORE, radius, (float) distance);
                float ring = (float) (distance - radius * RIM_AT) / (radius * RIM_WIDTH);
                float bank = (float) Math.exp(-ring * ring) * RIM_STRENGTH;
                if (core < 0.01f && bank < 0.01f) continue;
                touch(cellX, cellZ, core, bank);
            }
        }
    }

    private void touch(int cellX, int cellZ, float core, float bank) {
        long key = chunkKey(cellX, cellZ);
        Track old = tracks.get(key);
        float fade = trackFade(old);
        float oldDepth = old == null ? 0 : old.depth * fade;
        float oldRim = old == null ? 0 : old.rim * fade;
        float depth = Math.max(oldDepth, oldDepth + (core - oldDepth) * SINK);
        float rim = Math.max(oldRim, bank);
        tracks.put(key, new Track(depth, rim, tick));
        if (depth - oldDepth < VISIBLE_CHANGE && rim - oldRim < VISIBLE_CHANGE) return;
        int x = Math.floorDiv(cellX, CELLS), z = Math.floorDiv(cellZ, CELLS);
        for (int dx = -1; dx <= 1; dx += 2) {
            for (int dz = -1; dz <= 1; dz += 2) markedChunks.put(chunkKey((x + dx) >> 4, (z + dz) >> 4), tick);
        }
    }

    private float trackFade(Track track) {
        return track == null ? 0 : Math.max(0, 1 - (tick - track.time) / (float) REFILL_TICKS);
    }

    private float troddenAt(int cellX, int cellZ) {
        Track track = tracks.get(chunkKey(cellX, cellZ));
        return track == null ? 0 : track.depth * trackFade(track);
    }

    private float rimAt(int cellX, int cellZ) {
        Track track = tracks.get(chunkKey(cellX, cellZ));
        float fade = trackFade(track);
        return track == null ? 0 : track.rim * fade * (1 - track.depth * fade);
    }
    private float groundAt(ClientLevel level, int blockX, int blockZ) {
        if (!level.hasChunk(blockX >> 4, blockZ >> 4)) return Float.NaN;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ);
        if (top <= level.getMinY()) return Float.NaN;
        cursor.set(blockX, top - 1, blockZ);
        BlockState state = level.getBlockState(cursor);
        BlockPos surface = cursor.above();
        BlockState above = level.getBlockState(surface);
        if (!level.canSeeSky(surface) || !state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES)
            || !above.getFluidState().isEmpty() || !above.getCollisionShape(level, surface).isEmpty()) return Float.NaN;
        if (state.getBlock() instanceof SnowLayerBlock) return top - 1 + (float) state.getShape(level, cursor).max(Direction.Axis.Y);
        return state.isFaceSturdy(level, cursor, Direction.UP) ? top : Float.NaN;
    }

    private void build(ClientLevel level, BlockPos center) {
        originX = center.getX();
        originY = center.getY();
        originZ = center.getZ();
        int startX = originX - MESH_PADDING;
        int startZ = originZ - MESH_PADDING;
        for (int columnX = 0; columnX < SPAN; columnX++) {
            for (int columnZ = 0; columnZ < SPAN; columnZ++) {
                int column = columnX * SPAN + columnZ;
                base[column] = groundAt(level, startX + columnX, startZ + columnZ);
                readLight(level, column, startX + columnX, startZ + columnZ);
            }
        }
        for (int gridX = 0; gridX < GRID; gridX++) {
            for (int gridZ = 0; gridZ < GRID; gridZ++) {
                int cellX = startX * CELLS + gridX;
                int cellZ = startZ * CELLS + gridZ;
                gridTrodden[gridX * GRID + gridZ] = (troddenAt(cellX - 1, cellZ - 1) + troddenAt(cellX, cellZ - 1) + troddenAt(cellX - 1, cellZ) + troddenAt(cellX, cellZ)) / 4;
                gridRim[gridX * GRID + gridZ] = (rimAt(cellX - 1, cellZ - 1) + rimAt(cellX, cellZ - 1) + rimAt(cellX - 1, cellZ) + rimAt(cellX, cellZ)) / 4;
            }
        }
        vertexCount = 0;
        for (int columnX = 1; columnX <= 16; columnX++) {
            for (int columnZ = 1; columnZ <= 16; columnZ++) {
                if (!Float.isNaN(base[columnX * SPAN + columnZ])) buildTile(columnX, columnZ);
            }
        }
    }

    private void readLight(ClientLevel level, int column, int blockX, int blockZ) {
        int blockY = Float.isNaN(base[column]) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ) : (int) Math.ceil(base[column]);
        cursor.set(blockX, blockY, blockZ);
        skyLight[column] = level.getBrightness(LightLayer.SKY, cursor);
        blockLight[column] = level.getBrightness(LightLayer.BLOCK, cursor);
    }

    private int lightAt(float posX, float posZ) {
        float alongX = Math.clamp(posX - 0.5f, 0, SPAN - 1);
        float alongZ = Math.clamp(posZ - 0.5f, 0, SPAN - 1);
        int columnX = Math.min((int) alongX, SPAN - 2);
        int columnZ = Math.min((int) alongZ, SPAN - 2);
        float fracX = alongX - columnX;
        float fracZ = alongZ - columnZ;
        float sky = bilinear(skyLight, columnX, columnZ, fracX, fracZ);
        float block = bilinear(blockLight, columnX, columnZ, fracX, fracZ);
        return 0xFF000000 | Math.round(sky * 17) << 16 | Math.round(block * 17) << 8;
    }

    private static float bilinear(float[] values, int columnX, int columnZ, float fracX, float fracZ) {
        int corner = columnX * SPAN + columnZ;
        float near = values[corner] + (values[corner + SPAN] - values[corner]) * fracX;
        float far = values[corner + 1] + (values[corner + SPAN + 1] - values[corner + 1]) * fracX;
        return near + (far - near) * fracZ;
    }

    private void buildTile(int columnX, int columnZ) {
        float ground = base[columnX * SPAN + columnZ];
        int gridX = columnX * CELLS;
        int gridZ = columnZ * CELLS;
        for (int i = 0; i < TILE; i++) {
            for (int j = 0; j < TILE; j++) tileHeight[i * TILE + j] = height(ground, gridX + i - 1, gridZ + j - 1);
        }
        ensureRoom(CELLS * CELLS * 4 + CELLS * 16);
        float wrapX = Math.floorMod(originX - MESH_PADDING + columnX, (int) WRAP);
        float wrapZ = Math.floorMod(originZ - MESH_PADDING + columnZ, (int) WRAP);
        for (int i = 0; i < CELLS; i++) {
            for (int j = 0; j < CELLS; j++) {
                surfaceVertex(gridX, gridZ, i, j, wrapX, wrapZ);
                surfaceVertex(gridX, gridZ, i, j + 1, wrapX, wrapZ);
                surfaceVertex(gridX, gridZ, i + 1, j + 1, wrapX, wrapZ);
                surfaceVertex(gridX, gridZ, i + 1, j, wrapX, wrapZ);
            }
        }
        if (dropsAt(columnX + 1, columnZ, ground)) skirt(ground, gridX, gridZ, CELLS, 0, 0, 1, 1, 0, wrapZ);
        if (dropsAt(columnX - 1, columnZ, ground)) skirt(ground, gridX, gridZ, 0, 0, 0, 1, -1, 0, wrapZ);
        if (dropsAt(columnX, columnZ + 1, ground)) skirt(ground, gridX, gridZ, 0, CELLS, 1, 0, 0, 1, wrapX);
        if (dropsAt(columnX, columnZ - 1, ground)) skirt(ground, gridX, gridZ, 0, 0, 1, 0, 0, -1, wrapX);
    }

    private boolean dropsAt(int columnX, int columnZ, float ground) {
        if (columnX < 0 || columnZ < 0 || columnX >= SPAN || columnZ >= SPAN) return false;
        float neighbour = base[columnX * SPAN + columnZ];
        return Float.isNaN(neighbour) || neighbour < ground - 0.01f;
    }

    private float height(float ground, int gridX, int gridZ) {
        float posX = gridX * CELL;
        float posZ = gridZ * CELL;
        int clampedX = Math.clamp(gridX, 0, GRID - 1);
        int clampedZ = Math.clamp(gridZ, 0, GRID - 1);
        float sunk = gridTrodden[clampedX * GRID + clampedZ];
        float bank = gridRim[clampedX * GRID + clampedZ];
        float lip = lip(ground, posX, posZ);
        float worldX = originX - MESH_PADDING + posX;
        float worldZ = originZ - MESH_PADDING + posZ;
        float thickness = (DEPTH + (drift(worldX, worldZ) - 0.5f) * 2 * DEPTH_NOISE * chunkEdgeFade(worldX, worldZ)) * lip;
        return ground + thickness * (1 - sunk * (1 - TRODDEN_KEEP)) + bank * RIM_HEIGHT * lip;
    }

    private static float chunkEdgeFade(float worldX, float worldZ) {
        float insideX = worldX - (float) Math.floor(worldX / 16) * 16;
        float insideZ = worldZ - (float) Math.floor(worldZ / 16) * 16;
        float edge = Math.min(Math.min(insideX, 16 - insideX), Math.min(insideZ, 16 - insideZ));
        return smoothstep(0, NOISE_EDGE, edge);
    }

    private float lip(float ground, float posX, float posZ) {
        float lowest = Float.MAX_VALUE;
        float wall = Float.MAX_VALUE;
        int fromX = (int) Math.floor(posX - DRIFT_REACH);
        int toX = (int) Math.floor(posX + DRIFT_REACH);
        int fromZ = (int) Math.floor(posZ - DRIFT_REACH);
        int toZ = (int) Math.floor(posZ + DRIFT_REACH);
        for (int columnX = fromX; columnX <= toX; columnX++) {
            for (int columnZ = fromZ; columnZ <= toZ; columnZ++) {
                if (columnX < 0 || columnZ < 0 || columnX >= SPAN || columnZ >= SPAN) continue;
                float neighbour = base[columnX * SPAN + columnZ];
                float awayX = Math.max(Math.max(columnX - posX, posX - columnX - 1), 0);
                float awayZ = Math.max(Math.max(columnZ - posZ, posZ - columnZ - 1), 0);
                float away = (float) Math.sqrt(awayX * awayX + awayZ * awayZ);
                if (Float.isNaN(neighbour) || neighbour < ground - 0.01f) lowest = Math.min(lowest, away);
                else if (neighbour > ground + WALL) wall = Math.min(wall, away);
            }
        }
        float lip = LIP_KEEP + (1 - LIP_KEEP) * smoothstep(0, LIP, lowest);
        return lip * (1 + DRIFT * (1 - smoothstep(0, DRIFT_REACH, wall)));
    }

    private void surfaceVertex(int gridX, int gridZ, int i, int j, float wrapX, float wrapZ) {
        float center = tileHeight[(i + 1) * TILE + j + 1];
        float slopeX = (tileHeight[(i + 2) * TILE + j + 1] - tileHeight[i * TILE + j + 1]) / (2 * CELL);
        float slopeZ = (tileHeight[(i + 1) * TILE + j + 2] - tileHeight[(i + 1) * TILE + j]) / (2 * CELL);
        float length = (float) Math.sqrt(slopeX * slopeX + 1 + slopeZ * slopeZ);
        int grid = Math.clamp(gridX + i, 0, GRID - 1) * GRID + Math.clamp(gridZ + j, 0, GRID - 1);
        float posX = (gridX + i) * CELL;
        float posZ = (gridZ + j) * CELL;
        put(posX - MESH_PADDING, center - originY, posZ - MESH_PADDING,
            -slopeX / length, 1 / length, -slopeZ / length, wrapX + i * CELL, wrapZ + j * CELL, gridTrodden[grid], lightAt(posX, posZ));
    }

    private void skirt(float ground, int gridX, int gridZ, int i, int j, int alongX, int alongZ, int normalX, int normalZ, float wrap) {
        float roundX = normalX * SKIRT_ROUNDING;
        float roundZ = normalZ * SKIRT_ROUNDING;
        float roundLength = (float) Math.sqrt(roundX * roundX + 1 + roundZ * roundZ);
        for (int step = 0; step < CELLS; step++) {
            int fromI = i + alongX * step;
            int fromJ = j + alongZ * step;
            int toI = fromI + alongX;
            int toJ = fromJ + alongZ;
            float fromTop = tileHeight[(fromI + 1) * TILE + fromJ + 1] - originY;
            float toTop = tileHeight[(toI + 1) * TILE + toJ + 1] - originY;
            float bottom = ground - originY;
            float fromX = (gridX + fromI) * CELL;
            float fromZ = (gridZ + fromJ) * CELL;
            float toX = (gridX + toI) * CELL;
            float toZ = (gridZ + toJ) * CELL;
            int fromLight = lightAt(fromX + normalX * 0.5f, fromZ + normalZ * 0.5f);
            int toLight = lightAt(toX + normalX * 0.5f, toZ + normalZ * 0.5f);
            float fromU = wrap + step * CELL;
            float toU = fromU + CELL;
            put(fromX - MESH_PADDING, bottom, fromZ - MESH_PADDING, normalX, 0, normalZ, fromU, bottom, 0, fromLight);
            put(fromX - MESH_PADDING, fromTop, fromZ - MESH_PADDING, roundX / roundLength, 1 / roundLength, roundZ / roundLength, fromU, fromTop, 0, fromLight);
            put(toX - MESH_PADDING, toTop, toZ - MESH_PADDING, roundX / roundLength, 1 / roundLength, roundZ / roundLength, toU, toTop, 0, toLight);
            put(toX - MESH_PADDING, bottom, toZ - MESH_PADDING, normalX, 0, normalZ, toU, bottom, 0, toLight);
        }
    }

    private void put(float posX, float posY, float posZ, float normalX, float normalY, float normalZ, float u, float v, float sunk, int color) {
        int offset = vertexCount * STRIDE;
        vertices[offset] = posX;
        vertices[offset + 1] = posY;
        vertices[offset + 2] = posZ;
        vertices[offset + 3] = normalX;
        vertices[offset + 4] = normalY;
        vertices[offset + 5] = normalZ;
        vertices[offset + 6] = u;
        vertices[offset + 7] = v;
        vertices[offset + 8] = sunk;
        colors[vertexCount] = color;
        vertexCount++;
    }

    private void ensureRoom(int more) {
        if (vertexCount + more <= colors.length) return;
        int size = Math.max(colors.length * 2, vertexCount + more);
        vertices = Arrays.copyOf(vertices, size * STRIDE);
        colors = Arrays.copyOf(colors, size);
    }

    void render(World3D world, float partialTicks, float visibility) {
        Vec3 camera = world.camera();
        Vector3f sun = sunDirection(partialTicks);
        int sunBytes = toByte(sun.y) << 24 | toByte(sun.x);
        int coverage = Math.round(visibility * 1000);
        var frustum = Minecraft.getInstance().gameRenderer.mainCamera().getCullFrustum();
        List<FarChunk> visible = new ArrayList<>();
        List<DetailMesh> marked = new ArrayList<>();
        for (var entry : distant.entrySet()) {
            FarChunk chunk = entry.getValue();
            if (chunk.strips.isEmpty() || frustum != null && !frustum.isVisible(chunk.bounds)) continue;
            DetailMesh detail = details.get(entry.getKey());
            if (detail == null) visible.add(chunk);
            else marked.add(detail);
        }
        if (visible.isEmpty() && marked.isEmpty()) return;
        world.submitAfterTerrain(type(), (pose, buffer) -> {
            for (FarChunk chunk : visible) {
                for (FarStrip strip : chunk.strips) distantQuad(pose, buffer, camera, strip, strip.from, strip.to, strip.light | sunBytes, coverage);
                for (FarSkirt skirt : chunk.skirts) distantSkirt(pose, buffer, camera, skirt, skirt.light | sunBytes, coverage);
            }
            for (DetailMesh mesh : marked) {
                float x = (float) (mesh.originX - camera.x);
                float y = (float) (mesh.originY - camera.y);
                float z = (float) (mesh.originZ - camera.z);
                float[] data = mesh.data;
                for (int i = 0; i < mesh.colors.length; i++) {
                    int offset = i * STRIDE;
                    buffer.addVertex(pose, data[offset] + x, data[offset + 1] + y, data[offset + 2] + z)
                        .setColor(mesh.colors[i] & 0x00FFFF00 | sunBytes)
                        .setUv(data[offset + 6], data[offset + 7])
                        .setUv1(Math.round(data[offset + 3] * NORMAL_SCALE), Math.round(data[offset + 5] * NORMAL_SCALE))
                        .setUv2(Math.round(data[offset + 8] * 1000), coverage)
                        .setNormal(data[offset + 3], data[offset + 4], data[offset + 5]);
                }
            }
        });
    }
    private static void distantQuad(com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer,
                                    Vec3 camera, FarStrip strip, int from, int to, int light, int coverage) {
        float y = (float) (strip.height - camera.y);
        for (int corner = 0; corner < 4; corner++) {
            int x = corner < 2 ? from : to;
            int z = strip.z + (corner == 1 || corner == 2 ? 1 : 0);
            buffer.addVertex(pose, (float) (x - camera.x), y, (float) (z - camera.z)).setColor(light)
                .setUv(Math.floorMod(from, (int) WRAP) + x - from, Math.floorMod(strip.z, (int) WRAP) + z - strip.z)
                .setUv1(0, 0).setUv2(0, coverage).setNormal(0, 1, 0);
        }
    }

    private static void distantSkirt(com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer,
                                     Vec3 camera, FarSkirt skirt, int light, int coverage) {
        float normalX = Math.signum(skirt.z1 - skirt.z0);
        float normalZ = Math.signum(skirt.x0 - skirt.x1);
        float bottom = (float) (skirt.bottom - camera.y);
        float top = (float) (skirt.top - camera.y);
        float x0 = (float) (skirt.x0 - camera.x), z0 = (float) (skirt.z0 - camera.z);
        float x1 = (float) (skirt.x1 - camera.x), z1 = (float) (skirt.z1 - camera.z);
        float u0 = Math.floorMod(skirt.x0 + skirt.z0, (int) WRAP);
        float u1 = u0 + 1;
        buffer.addVertex(pose, x0, bottom, z0).setColor(light).setUv(u0, 0).setUv1(0, 0).setUv2(0, coverage).setNormal(normalX, 0, normalZ);
        buffer.addVertex(pose, x0, top, z0).setColor(light).setUv(u0, DEPTH).setUv1(0, 0).setUv2(0, coverage).setNormal(normalX, 0, normalZ);
        buffer.addVertex(pose, x1, top, z1).setColor(light).setUv(u1, DEPTH).setUv1(0, 0).setUv2(0, coverage).setNormal(normalX, 0, normalZ);
        buffer.addVertex(pose, x1, bottom, z1).setColor(light).setUv(u1, 0).setUv1(0, 0).setUv2(0, coverage).setNormal(normalX, 0, normalZ);
    }

    private static int toByte(float direction) {
        return Math.clamp(Math.round((direction * 0.5f + 0.5f) * 255), 0, 255);
    }

    private static Vector3f sunDirection(float partialTicks) {
        float angle = Minecraft.getInstance().gameRenderer.mainCamera().attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partialTicks);
        return new Matrix4f().rotateY((float) Math.toRadians(-90)).rotateX((float) Math.toRadians(angle)).transformDirection(new Vector3f(0, 1, 0));
    }

    private static float drift(float worldX, float worldZ) {
        return noise(worldX / 3.1f, worldZ / 3.1f) * 0.65f + noise(worldX / 1.2f + 17.3f, worldZ / 1.2f - 4.1f) * 0.35f;
    }

    private static float noise(float posX, float posZ) {
        int cornerX = (int) Math.floor(posX);
        int cornerZ = (int) Math.floor(posZ);
        float fracX = posX - cornerX;
        float fracZ = posZ - cornerZ;
        float easeX = fracX * fracX * fracX * (fracX * (fracX * 6 - 15) + 10);
        float easeZ = fracZ * fracZ * fracZ * (fracZ * (fracZ * 6 - 15) + 10);
        float top = hash(cornerX, cornerZ) + (hash(cornerX + 1, cornerZ) - hash(cornerX, cornerZ)) * easeX;
        float bottom = hash(cornerX, cornerZ + 1) + (hash(cornerX + 1, cornerZ + 1) - hash(cornerX, cornerZ + 1)) * easeX;
        return top + (bottom - top) * easeZ;
    }

    private static float hash(int posX, int posZ) {
        int mixed = posX * 374761393 + posZ * 668265263;
        mixed = (mixed ^ (mixed >>> 13)) * 1274126177;
        return ((mixed ^ (mixed >>> 16)) & 0xFFFF) / 65535f;
    }

    private static float smoothstep(float from, float to, float value) {
        float progress = Math.clamp((value - from) / (to - from), 0, 1);
        return progress * progress * (3 - 2 * progress);
    }
}
