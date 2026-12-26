package dev.features.map;

import dev.boot.Ruhtles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.lwjgl.system.MemoryUtil;

final class MapImage {
    static final int SIZE = 192;
    private static final int HALF = SIZE / 2;
    private static final int MARGIN = 12;
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "dynamic/map");
    private static final int UNKNOWN = ARGB.toABGR(0xFF0C0C0E);
    private static final int VOID = ARGB.toABGR(0xFF060607);
    private static final float FILL_BUDGET = 3000;
    private static final float REFRESH_BUDGET = 500;

    private static final byte UNSCANNED = 0;
    private static final byte DONE = 1;
    private static final byte UNLOADED = 2;

    private int[] colors = new int[SIZE * SIZE];
    private int[] heights = new int[SIZE * SIZE];
    private byte[] states = new byte[SIZE * SIZE];
    private int[] spareColors = new int[SIZE * SIZE];
    private int[] spareHeights = new int[SIZE * SIZE];
    private byte[] spareStates = new byte[SIZE * SIZE];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private DynamicTexture texture;
    private ClientLevel level;
    private int originX;
    private int originZ;
    private int scale = 1;
    private int cursor;
    private int pending;
    private boolean refreshing;
    private boolean dirty;

    int scale() {
        return scale;
    }

    int originX() {
        return originX;
    }

    int originZ() {
        return originZ;
    }

    float progress() {
        return 1 - pending / (float) (SIZE * SIZE);
    }

    Identifier update(Minecraft mc) {
        LocalPlayer player = mc.player;
        ClientLevel world = mc.level;
        if (player == null || world == null) return null;
        if (texture == null) {
            texture = new DynamicTexture(() -> "ruhtles map", SIZE, SIZE, false);
            mc.getTextureManager().register(ID, texture);
            reset(world, player.getBlockX(), player.getBlockZ(), true);
        }
        if (world != level) reset(world, player.getBlockX(), player.getBlockZ(), true);

        int dx = Math.floorDiv(player.getBlockX() - originX, scale);
        int dz = Math.floorDiv(player.getBlockZ() - originZ, scale);
        if (Math.abs(dx) > MARGIN || Math.abs(dz) > MARGIN) shift(dx, dz);

        scan(world, player);
        if (dirty) {
            MemoryUtil.memIntBuffer(texture.getPixels().getPointer(), SIZE * SIZE).put(colors, 0, SIZE * SIZE);
            texture.upload();
            dirty = false;
        }
        return ID;
    }

    void setScale(int next, int playerX, int playerZ) {
        if (next == scale || level == null) return;
        int oldScale = scale;
        int oldX = originX;
        int oldZ = originZ;
        scale = next;
        originX = Math.floorDiv(playerX, scale) * scale;
        originZ = Math.floorDiv(playerZ, scale) * scale;
        for (int iz = 0; iz < SIZE; iz++) {
            for (int ix = 0; ix < SIZE; ix++) {
                int ox = HALF + Math.floorDiv(originX + (ix - HALF) * scale - oldX, oldScale);
                int oz = HALF + Math.floorDiv(originZ + (iz - HALF) * scale - oldZ, oldScale);
                int i = iz * SIZE + ix;
                if (ox >= 0 && ox < SIZE && oz >= 0 && oz < SIZE) {
                    spareColors[i] = colors[oz * SIZE + ox];
                    spareHeights[i] = heights[oz * SIZE + ox];
                } else {
                    spareColors[i] = UNKNOWN;
                    spareHeights[i] = 0;
                }
                spareStates[i] = UNSCANNED;
            }
        }
        swap();
        pending = SIZE * SIZE;
        cursor = 0;
        refreshing = false;
        dirty = true;
    }

    private void reset(ClientLevel world, int playerX, int playerZ, boolean clear) {
        level = world;
        originX = Math.floorDiv(playerX, scale) * scale;
        originZ = Math.floorDiv(playerZ, scale) * scale;
        if (clear) java.util.Arrays.fill(colors, UNKNOWN);
        java.util.Arrays.fill(states, UNSCANNED);
        pending = SIZE * SIZE;
        cursor = 0;
        refreshing = false;
        dirty = true;
    }

    private void shift(int dx, int dz) {
        if (Math.abs(dx) >= SIZE || Math.abs(dz) >= SIZE) {
            reset(level, originX + dx * scale, originZ + dz * scale, true);
            return;
        }
        originX += dx * scale;
        originZ += dz * scale;
        int missing = 0;
        for (int iz = 0; iz < SIZE; iz++) {
            int sz = iz + dz;
            for (int ix = 0; ix < SIZE; ix++) {
                int sx = ix + dx;
                int i = iz * SIZE + ix;
                if (sx >= 0 && sx < SIZE && sz >= 0 && sz < SIZE) {
                    int s = sz * SIZE + sx;
                    spareColors[i] = colors[s];
                    spareHeights[i] = heights[s];
                    spareStates[i] = states[s];
                } else {
                    spareColors[i] = UNKNOWN;
                    spareHeights[i] = 0;
                    spareStates[i] = UNSCANNED;
                }
                if (spareStates[i] == UNSCANNED) missing++;
            }
        }
        swap();
        pending = missing;
        if (pending > 0) refreshing = false;
        dirty = true;
    }

    private void swap() {
        int[] c = colors;
        colors = spareColors;
        spareColors = c;
        int[] h = heights;
        heights = spareHeights;
        spareHeights = h;
        byte[] s = states;
        states = spareStates;
        spareStates = s;
    }

    private void scan(ClientLevel world, LocalPlayer player) {
        boolean ceiling = world.dimensionType().hasCeiling();
        int caveTop = Math.min(player.getBlockY() + 1, world.getMaxY());
        float budget = refreshing ? REFRESH_BUDGET : FILL_BUDGET;
        int total = SIZE * SIZE;
        LevelChunk chunk = null;
        int chunkX = Integer.MIN_VALUE;
        int chunkZ = Integer.MIN_VALUE;
        for (int steps = 0; steps < total && budget > 0; steps++) {
            int i = cursor;
            cursor++;
            if (cursor >= total) {
                cursor = 0;
                refreshing = pending == 0;
            }
            byte state = states[i];
            if (!refreshing && state != UNSCANNED) continue;

            int ix = i % SIZE;
            int iz = i / SIZE;
            int wx = originX + (ix - HALF) * scale + scale / 2;
            int wz = originZ + (iz - HALF) * scale + scale / 2;
            int cx = wx >> 4;
            int cz = wz >> 4;
            if (cx != chunkX || cz != chunkZ) {
                chunk = world.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                chunkX = cx;
                chunkZ = cz;
            }
            if (chunk == null || chunk.isEmpty()) {
                if (state == UNSCANNED) pending--;
                if (state == DONE) {
                    colors[i] = UNKNOWN;
                    dirty = true;
                }
                states[i] = UNLOADED;
                budget -= 0.05f;
                continue;
            }
            int color = column(world, chunk, wx, wz, ceiling, caveTop, i, ix, iz);
            if (state == UNSCANNED) pending--;
            states[i] = DONE;
            if (colors[i] != color) {
                colors[i] = color;
                dirty = true;
            }
            budget -= 1;
        }
    }

    private int column(ClientLevel world, LevelChunk chunk, int wx, int wz, boolean ceiling, int caveTop, int i, int ix, int iz) {
        int minY = world.getMinY();
        int y = ceiling ? caveTop : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz);
        BlockState state;
        MapColor mapColor;
        do {
            pos.set(wx, y, wz);
            state = chunk.getBlockState(pos);
            mapColor = state.getMapColor(world, pos);
            y--;
        } while (mapColor == MapColor.NONE && y >= minY);
        int top = y + 1;

        int depth = 0;
        if (!state.getFluidState().isEmpty()) {
            int below = top - 1;
            while (below >= minY && depth < 16) {
                pos.set(wx, below, wz);
                if (chunk.getBlockState(pos).getFluidState().isEmpty()) break;
                depth++;
                below--;
            }
        }
        heights[i] = top;
        if (mapColor == MapColor.NONE) return VOID;

        int parity = (Math.floorDiv(wx, scale) + Math.floorDiv(wz, scale)) & 1;
        MapColor.Brightness brightness;
        if (mapColor == MapColor.WATER) {
            double diff = depth * 0.1 + parity * 0.2;
            brightness = diff < 0.5 ? MapColor.Brightness.HIGH : diff > 0.9 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        } else {
            int north = iz > 0 && states[i - SIZE] == DONE ? heights[i - SIZE] : top;
            double diff = (top - north) * 4.0 / (scale + 4) + (parity - 0.5) * 0.4;
            brightness = diff > 0.6 ? MapColor.Brightness.HIGH : diff < -0.6 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        }
        return ARGB.toABGR(mapColor.calculateARGBColor(brightness));
    }
}
