package dev.features.visuals.esp;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.event.world.BlockUpdateEvent;
import dev.core.event.world.ChunkDataEvent;
import dev.core.event.world.ChunkUnloadEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.BoxFx;
import dev.gfx.world.World3D;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class Search extends Module {
    private static final List<String> KINDS = List.of("Diamond", "Emerald", "Gold", "Iron", "Ancient Debris", "Redstone",
        "Lapis", "Coal", "Copper", "Quartz", "Spawner");
    private static final int[] KIND_COLORS = { 0xFF5EE8FF, 0xFF3DDC84, 0xFFFFD34D, 0xFFE8C2A8, 0xFFB06A4E, 0xFFFF3B3B,
        0xFF3D6BFF, 0xFF9A9A9A, 0xFFF08A55, 0xFFF2EDE4, 0xFFB46CFF };
    private static final int SECTIONS_PER_TICK = 32;
    private static final int MAX_IN_FLIGHT = 96;
    private static final int DISCOVER_TICKS = 10;
    private static final float FADE_IN = 0.4f;

    private final MultiModeSetting blocks = add(new MultiModeSetting("Blocks", "Which blocks are found", KINDS,
        "Diamond", "Emerald", "Gold", "Ancient Debris", "Spawner"));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away blocks are shown, in blocks", 64, 16, 192, 8));
    private final NumberSetting limit = add(new NumberSetting("Limit", "At most this many blocks are drawn, the nearest first", 1500, 100, 8000, 100));
    private final ModeSetting colors = add(new ModeSetting("Colors", "Block: the color of each ore. Theme: the client accent. Custom: one color",
        "Block", List.of("Block", "Theme", "Custom")));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> colors.is("Custom")));
    private final BooleanSetting outline = add(new BooleanSetting("Outline", "A glowing line along the edges", true));
    private final BooleanSetting glow = add(new BooleanSetting("Glow", "Soft light around the lines", true).visibleWhen(outline::isEnabled));
    private final BooleanSetting fill = add(new BooleanSetting("Fill", "A translucent wash over the faces", true));
    private final NumberSetting fillOpacity = add(new NumberSetting("Fill Opacity", "How strong the wash over the faces is", 0.14, 0.02, 0.6, 0.01)
        .visibleWhen(fill::isEnabled));
    private final BooleanSetting merge = add(new BooleanSetting("Merge", "Touching blocks of one kind share one outline", true));

    private record Result(long section, int generation, long[] positions, byte[] kinds) {
    }

    private static final ExecutorService SCANNER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Ruhtles Search");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private final ConcurrentLinkedQueue<Result> results = new ConcurrentLinkedQueue<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile int generation;
    private volatile Reference2ByteOpenHashMap<Block> table = new Reference2ByteOpenHashMap<>();
    private Object pickedSet;

    private final Long2ByteOpenHashMap found = new Long2ByteOpenHashMap();
    private final Long2LongOpenHashMap foundAt = new Long2LongOpenHashMap();
    private final Long2ObjectOpenHashMap<LongOpenHashSet> bySection = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet scannedChunks = new LongOpenHashSet();
    private final LongArrayFIFOQueue pending = new LongArrayFIFOQueue();
    private final LongOpenHashSet pendingSet = new LongOpenHashSet();

    private int drawn;
    private int[] drawX = new int[256], drawY = new int[256], drawZ = new int[256], drawMasks = new int[256];
    private byte[] drawKinds = new byte[256];
    private long[] drawSince = new long[256];
    private final int[] counts = new int[KINDS.size()];
    private final int[] kindColors = new int[KINDS.size()];
    private boolean dirty;
    private int ticks;
    private double builtX, builtY, builtZ;
    private double builtShape = Double.NaN;

    private long[] candidates = new long[256];
    private double[] candidateDistance = new double[256];
    private int[] order = new int[256];

    public Search() {
        super("Search", "Ores and spawners outlined through walls", Category.RENDER);
        found.defaultReturnValue((byte) -1);
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        generation++;
        clearData();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        generation++;
        clearData();
    }

    private void reset() {
        generation++;
        clearData();
        pickedSet = blocks.get();
        Reference2ByteOpenHashMap<Block> next = new Reference2ByteOpenHashMap<>();
        next.defaultReturnValue((byte) -1);
        for (int kind = 0; kind < KINDS.size(); kind++) {
            if (!blocks.isEnabled(KINDS.get(kind))) continue;
            for (Block block : blocksOf(kind)) next.put(block, (byte) kind);
        }
        table = next;
        ticks = DISCOVER_TICKS;
    }

    private void clearData() {
        results.clear();
        found.clear();
        foundAt.clear();
        bySection.clear();
        scannedChunks.clear();
        pending.clear();
        pendingSet.clear();
        drawn = 0;
        java.util.Arrays.fill(counts, 0);
    }

    private static Block[] blocksOf(int kind) {
        return switch (kind) {
            case 0 -> new Block[] { Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE };
            case 1 -> new Block[] { Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE };
            case 2 -> new Block[] { Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE };
            case 3 -> new Block[] { Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE };
            case 4 -> new Block[] { Blocks.ANCIENT_DEBRIS };
            case 5 -> new Block[] { Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE };
            case 6 -> new Block[] { Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE };
            case 7 -> new Block[] { Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE };
            case 8 -> new Block[] { Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE };
            case 9 -> new Block[] { Blocks.NETHER_QUARTZ_ORE };
            default -> new Block[] { Blocks.SPAWNER };
        };
    }

    public int count(int kind) {
        return counts[kind];
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        ChunkPos pos = event.chunk.getPos();
        forgetChunk(pos.x(), pos.z());
    }

    @EventHandler
    private void onChunkUnload(ChunkUnloadEvent event) {
        forgetChunk(event.chunkPos.x(), event.chunkPos.z());
    }

    private void forgetChunk(int chunkX, int chunkZ) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        scannedChunks.remove(ChunkPos.pack(chunkX, chunkZ));
        for (int sy = level.getMinSectionY(); sy <= level.getMaxSectionY(); sy++) {
            LongOpenHashSet old = bySection.remove(SectionPos.asLong(chunkX, sy, chunkZ));
            if (old == null) continue;
            for (LongIterator it = old.iterator(); it.hasNext(); ) {
                long p = it.nextLong();
                found.remove(p);
                foundAt.remove(p);
            }
            dirty = true;
        }
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        BlockPos pos = event.blockPos;
        long section = SectionPos.asLong(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        if (!scannedChunks.contains(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4))) return;
        byte kind = table.getByte(event.newState.getBlock());
        long key = pos.asLong();
        if (kind >= 0) {
            if (found.put(key, kind) != kind) {
                foundAt.putIfAbsent(key, System.currentTimeMillis());
                bySection.computeIfAbsent(section, k -> new LongOpenHashSet()).add(key);
                dirty = true;
            }
        } else if (found.remove(key) >= 0) {
            foundAt.remove(key);
            LongOpenHashSet set = bySection.get(section);
            if (set != null) set.remove(key);
            dirty = true;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (blocks.get() != pickedSet) reset();

        applyResults();
        if (++ticks >= DISCOVER_TICKS) {
            ticks = 0;
            discover(level, mc.player.blockPosition());
        }
        handOut(level);

        Vec3 eye = mc.player.getEyePosition();
        double movedSqr = (eye.x - builtX) * (eye.x - builtX) + (eye.y - builtY) * (eye.y - builtY) + (eye.z - builtZ) * (eye.z - builtZ);
        double shape = range.get() * 31 + limit.get() * 7 + (merge.isEnabled() ? 1 : 0);
        if (shape != builtShape) {
            builtShape = shape;
            dirty = true;
        }
        if (dirty || movedSqr > 4) {
            dirty = false;
            builtX = eye.x;
            builtY = eye.y;
            builtZ = eye.z;
            rebuild(eye);
        }
    }

    private void discover(ClientLevel level, BlockPos center) {
        int centerX = center.getX() >> 4;
        int centerZ = center.getZ() >> 4;
        int radius = (int) Math.ceil(range.get() / 16) + 1;
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int cx = centerX + dx, cz = centerZ + dz;
                    long chunkKey = ChunkPos.pack(cx, cz);
                    if (scannedChunks.contains(chunkKey)) continue;
                    if (level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) == null) continue;
                    scannedChunks.add(chunkKey);
                    for (int sy = level.getMinSectionY(); sy <= level.getMaxSectionY(); sy++) {
                        long section = SectionPos.asLong(cx, sy, cz);
                        if (pendingSet.add(section)) pending.enqueue(section);
                    }
                }
            }
        }
    }

    private void handOut(ClientLevel level) {
        Reference2ByteOpenHashMap<Block> lookup = table;
        int given = 0;
        while (!pending.isEmpty() && given < SECTIONS_PER_TICK && inFlight.get() < MAX_IN_FLIGHT) {
            long section = pending.dequeueLong();
            pendingSet.remove(section);
            int cx = SectionPos.x(section), sy = SectionPos.y(section), cz = SectionPos.z(section);
            if (!scannedChunks.contains(ChunkPos.pack(cx, cz))) continue;
            LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            int index = level.getSectionIndexFromSectionY(sy);
            if (index < 0 || index >= chunk.getSections().length) continue;
            LevelChunkSection data = chunk.getSection(index);
            if (lookup.isEmpty() || data.hasOnlyAir() || !data.maybeHas(state -> lookup.containsKey(state.getBlock()))) {
                apply(section, null, null);
                continue;
            }
            given++;
            inFlight.incrementAndGet();
            int gen = generation;
            SCANNER.execute(() -> {
                try {
                    if (gen == generation) scan(section, data, lookup, gen);
                } finally {
                    inFlight.decrementAndGet();
                }
            });
        }
    }

    private void scan(long section, LevelChunkSection data, Reference2ByteOpenHashMap<Block> lookup, int gen) {
        int baseX = SectionPos.x(section) << 4, baseY = SectionPos.y(section) << 4, baseZ = SectionPos.z(section) << 4;
        long[] positions = new long[16];
        byte[] kinds = new byte[16];
        int count = 0;
        try {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = data.getBlockState(x, y, z);
                        byte kind = lookup.getByte(state.getBlock());
                        if (kind < 0) continue;
                        if (count == positions.length) {
                            positions = java.util.Arrays.copyOf(positions, count * 2);
                            kinds = java.util.Arrays.copyOf(kinds, count * 2);
                        }
                        positions[count] = BlockPos.asLong(baseX + x, baseY + y, baseZ + z);
                        kinds[count] = kind;
                        count++;
                    }
                }
            }
        } catch (RuntimeException e) {
            return;
        }
        results.add(new Result(section, gen, java.util.Arrays.copyOf(positions, count), java.util.Arrays.copyOf(kinds, count)));
    }

    private void applyResults() {
        Result result;
        int gen = generation;
        while ((result = results.poll()) != null) {
            if (result.generation != gen) continue;
            if (!scannedChunks.contains(ChunkPos.pack(SectionPos.x(result.section), SectionPos.z(result.section)))) continue;
            apply(result.section, result.positions, result.kinds);
        }
    }

    private void apply(long section, long[] positions, byte[] kinds) {
        LongOpenHashSet old = bySection.remove(section);
        int count = positions == null ? 0 : positions.length;
        LongOpenHashSet next = count == 0 ? null : new LongOpenHashSet(count);
        for (int i = 0; i < count; i++) next.add(positions[i]);
        if (old != null) {
            for (LongIterator it = old.iterator(); it.hasNext(); ) {
                long p = it.nextLong();
                if (next != null && next.contains(p)) continue;
                found.remove(p);
                foundAt.remove(p);
            }
            dirty = true;
        }
        if (next == null) return;
        long now = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            found.put(positions[i], kinds[i]);
            foundAt.putIfAbsent(positions[i], now);
        }
        bySection.put(section, next);
        dirty = true;
    }

    private void rebuild(Vec3 eye) {
        double max = range.get();
        double maxSqr = max * max;
        int n = 0;
        for (ObjectIterator<Long2ByteMap.Entry> it = found.long2ByteEntrySet().fastIterator(); it.hasNext(); ) {
            long p = it.next().getLongKey();
            double dx = BlockPos.getX(p) + 0.5 - eye.x, dy = BlockPos.getY(p) + 0.5 - eye.y, dz = BlockPos.getZ(p) + 0.5 - eye.z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d > maxSqr) continue;
            if (n == candidates.length) {
                candidates = java.util.Arrays.copyOf(candidates, n * 2);
                candidateDistance = java.util.Arrays.copyOf(candidateDistance, n * 2);
            }
            candidates[n] = p;
            candidateDistance[n] = d;
            n++;
        }
        int keep = Math.min(n, limit.getInt());
        if (order.length < n) order = new int[candidates.length];
        for (int i = 0; i < n; i++) order[i] = i;
        if (keep < n) {
            double[] distance = candidateDistance;
            IntArrays.quickSort(order, 0, n, (a, b) -> Double.compare(distance[a], distance[b]));
        }
        if (drawX.length < keep) {
            int size = Math.max(keep, drawX.length * 2);
            drawX = new int[size];
            drawY = new int[size];
            drawZ = new int[size];
            drawMasks = new int[size];
            drawKinds = new byte[size];
            drawSince = new long[size];
        }
        java.util.Arrays.fill(counts, 0);
        boolean merged = merge.isEnabled();
        for (int i = 0; i < keep; i++) {
            long p = candidates[order[i]];
            byte kind = found.get(p);
            drawX[i] = BlockPos.getX(p);
            drawY[i] = BlockPos.getY(p);
            drawZ[i] = BlockPos.getZ(p);
            drawKinds[i] = kind;
            drawSince[i] = foundAt.get(p);
            drawMasks[i] = merged ? masks(p, kind) : BoxFx.ALL_FACES | BoxFx.ALL_EDGES << 6;
            counts[kind]++;
        }
        drawn = keep;
    }

    private int masks(long p, byte kind) {
        int near = 0;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int axes = (dx != 0 ? 1 : 0) + (dy != 0 ? 1 : 0) + (dz != 0 ? 1 : 0);
                    if (axes == 0 || axes == 3) continue;
                    if (found.get(BlockPos.offset(p, dx, dy, dz)) == kind) near |= 1 << ((dx + 1) + 3 * (dy + 1) + 9 * (dz + 1));
                }
            }
        }
        int faces = 0;
        if (!has(near, 0, -1, 0)) faces |= 1;
        if (!has(near, 0, 1, 0)) faces |= 2;
        if (!has(near, 0, 0, -1)) faces |= 4;
        if (!has(near, 0, 0, 1)) faces |= 8;
        if (!has(near, -1, 0, 0)) faces |= 16;
        if (!has(near, 1, 0, 0)) faces |= 32;
        int edges = 0;
        for (int i = 0; i < 12; i++) {
            int u = (i & 1) == 0 ? -1 : 1;
            int v = (i & 2) == 0 ? -1 : 1;
            boolean a, b, c;
            if (i < 4) {
                a = has(near, 0, u, 0);
                b = has(near, 0, 0, v);
                c = has(near, 0, u, v);
            } else if (i < 8) {
                a = has(near, u, 0, 0);
                b = has(near, 0, 0, v);
                c = has(near, u, 0, v);
            } else {
                a = has(near, u, 0, 0);
                b = has(near, 0, v, 0);
                c = has(near, u, v, 0);
            }
            if (!a && !b || a && b && !c) edges |= 1 << i;
        }
        return faces | edges << 6;
    }

    private static boolean has(int near, int dx, int dy, int dz) {
        return (near & 1 << ((dx + 1) + 3 * (dy + 1) + 9 * (dz + 1))) != 0;
    }

    private int colorOf(int kind) {
        return switch (colors.get()) {
            case "Theme" -> dev.ui.kit.Theme.accentNow();
            case "Custom" -> Color.withAlpha(color.getColor(), 255);
            default -> KIND_COLORS[kind];
        };
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (drawn == 0) return;
        World3D.Mesh mesh = event.world.mesh(World3D.Layer.GLOW_XRAY);
        Vec3 camera = event.world.camera();
        double camX = camera.x, camY = camera.y, camZ = camera.z;
        double max = range.get();
        long now = System.currentTimeMillis();
        float fillAlpha = fillOpacity.getFloat();
        boolean drawFill = fill.isEnabled(), drawLines = outline.isEnabled(), drawGlow = glow.isEnabled();
        int[] base = kindColors;
        for (int k = 0; k < base.length; k++) base[k] = colorOf(k);
        for (int i = 0; i < drawn; i++) {
            double x0 = drawX[i], y0 = drawY[i], z0 = drawZ[i];
            double cx = x0 + 0.5 - camX, cy = y0 + 0.5 - camY, cz = z0 + 0.5 - camZ;
            float alpha = BoxFx.distanceFade(cx * cx + cy * cy + cz * cz, max);
            float age = Math.min(1, (now - drawSince[i]) / (FADE_IN * 1000));
            alpha *= age * age * (3 - 2 * age);
            if (alpha <= 0.004f) continue;
            int color = base[drawKinds[i]];
            int masks = drawMasks[i];
            double e = 0.002;
            if (drawFill && (masks & BoxFx.ALL_FACES) != 0) {
                BoxFx.faces(mesh, x0 - e, y0 - e, z0 - e, x0 + 1 + e, y0 + 1 + e, z0 + 1 + e, masks & BoxFx.ALL_FACES,
                    Color.withAlpha(color, fillAlpha * alpha));
            }
            if (drawLines && (masks >> 6) != 0) {
                int core = Color.withAlpha(Color.lerp(color, 0xFFFFFFFF, 0.3f), 0.9f * alpha);
                int halo = drawGlow ? Color.withAlpha(color, 0.2f * alpha) : 0;
                BoxFx.edges(mesh, camX, camY, camZ, x0 - e, y0 - e, z0 - e, x0 + 1 + e, y0 + 1 + e, z0 + 1 + e, masks >> 6,
                    0.018, halo, core);
            }
        }
        mesh.submit();
    }
}
