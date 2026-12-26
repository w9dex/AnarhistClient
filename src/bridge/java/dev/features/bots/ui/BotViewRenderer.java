package dev.features.bots.ui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
import dev.features.bots.BotSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The bot camera of the bots card, ported from Britva's BotViewRenderer: a 128×72 image of what the bot sees, made by
 * casting one ray per pixel through the bot's own (background) level from its eyes — block map colours with biome tint
 * for grass and leaves, face and distance shading, a sky gradient — uploaded to a texture at most every 140 ms (slower
 * when a frame is expensive). Works for a bot in the background because its level and chunks live in its session; no
 * second GPU render pass of the level is needed.
 */
public final class BotViewRenderer {
    public static final int WIDTH = 128;
    public static final int HEIGHT = 72;
    private static final double FOV = 70.0;
    private static final double ASPECT = (double) WIDTH / HEIGHT;
    private static final double MAX_DISTANCE = 48.0;
    private static final int MAX_STEPS = 192;
    private static final long MIN_INTERVAL = 140L;
    private static final long MAX_INTERVAL = 1000L;
    private static final long COST_FACTOR = 12L;
    private static final int GROUND = 0xFF1A1A1E;
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "dynamic/bot_view");

    private @Nullable DynamicTexture texture;
    private final float[] depth = new float[WIDTH * HEIGHT];
    private @Nullable LocalPlayer lastPlayer;
    private long lastUpdate;
    private long interval = MIN_INTERVAL;

    /** Refreshes the image when due and returns its texture id, or null when the bot has no world yet. */
    public @Nullable Identifier texture(BotSession session) {
        LocalPlayer player = session.player();
        ClientLevel level = session.level();
        if (player == null || level == null) return null;
        long now = System.currentTimeMillis();
        if (texture == null) {
            texture = new DynamicTexture(() -> "Ruhtles bot view", WIDTH, HEIGHT, false);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            lastUpdate = 0;
        }
        if (player != lastPlayer || now - lastUpdate >= interval) {
            lastPlayer = player;
            lastUpdate = now;
            long started = System.nanoTime();
            renderPixels(player, level);
            texture.upload();
            long cost = (System.nanoTime() - started) / 1_000_000L;
            interval = Math.max(MIN_INTERVAL, Math.min(MAX_INTERVAL, cost * COST_FACTOR));
        }
        return TEXTURE;
    }

    public void release() {
        if (texture == null) return;
        Minecraft.getInstance().getTextureManager().release(TEXTURE);
        texture = null;
        lastPlayer = null;
    }

    /** Britva projectEntity: {x, y} in 0..1 of the image, 1 for players, the box height in 0..1; null when hidden. */
    public float @Nullable [] projectEntity(BotSession session, Entity entity) {
        LocalPlayer player = session.player();
        if (player == null) return null;
        double yaw = Math.toRadians(player.getYRot());
        double pitch = Math.toRadians(player.getXRot());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), ry = 0, rz = -Math.sin(yaw);
        double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
        double dx = entity.getX() - player.getX();
        double dy = entity.getY() + entity.getBbHeight() / 2 - player.getEyeY();
        double dz = entity.getZ() - player.getZ();
        double forward = dx * fx + dy * fy + dz * fz;
        if (forward <= 0.1) return null;
        double tan = Math.tan(Math.toRadians(FOV) / 2);
        double ndcX = (dx * rx + dy * ry + dz * rz) / forward / (tan * ASPECT);
        double ndcY = (dx * ux + dy * uy + dz * uz) / forward / tan;
        if (ndcX < -1 || ndcX > 1 || ndcY < -1 || ndcY > 1) return null;
        int px = Math.clamp((int) ((ndcX + 1) / 2 * WIDTH), 0, WIDTH - 1);
        int py = Math.clamp((int) ((1 - ndcY) / 2 * HEIGHT), 0, HEIGHT - 1);
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (depth[py * WIDTH + px] + 0.5 < distance) return null;
        double height = entity.getBbHeight() / forward / (tan * 2);
        return new float[] { (float) ((ndcX + 1) / 2), (float) ((1 - ndcY) / 2), entity instanceof Player ? 1 : 0, (float) height };
    }

    private void renderPixels(LocalPlayer player, ClientLevel level) {
        NativeImage pixels = texture == null ? null : texture.getPixels();
        if (pixels == null) return;
        double ox = player.getX(), oy = player.getEyeY(), oz = player.getZ();
        double yaw = Math.toRadians(player.getYRot());
        double pitch = Math.toRadians(player.getXRot());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), ry = 0, rz = -Math.sin(yaw);
        double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx;
        double tan = Math.tan(Math.toRadians(FOV) / 2);
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int y = 0; y < HEIGHT; y++) {
            double vertical = (1 - 2.0 * (y + 0.5) / HEIGHT) * tan;
            for (int x = 0; x < WIDTH; x++) {
                double horizontal = (2.0 * (x + 0.5) / WIDTH - 1) * tan * ASPECT;
                double dx = fx + rx * horizontal + ux * vertical;
                double dy = fy + ry * horizontal + uy * vertical;
                double dz = fz + rz * horizontal + uz * vertical;
                double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                int index = y * WIDTH + x;
                pixels.setPixel(x, y, ray(level, position, ox, oy, oz, dx / length, dy / length, dz / length, index, vertical));
            }
        }
    }

    private int ray(ClientLevel level, BlockPos.MutableBlockPos position, double ox, double oy, double oz, double dx, double dy, double dz, int index,
                    double vertical) {
        int bx = (int) Math.floor(ox), by = (int) Math.floor(oy), bz = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ddx = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx);
        double ddy = dy == 0 ? Double.MAX_VALUE : Math.abs(1 / dy);
        double ddz = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
        double nx = dx == 0 ? Double.MAX_VALUE : (dx > 0 ? bx + 1 - ox : ox - bx) * ddx;
        double ny = dy == 0 ? Double.MAX_VALUE : (dy > 0 ? by + 1 - oy : oy - by) * ddy;
        double nz = dz == 0 ? Double.MAX_VALUE : (dz > 0 ? bz + 1 - oz : oz - bz) * ddz;
        double distance = 0;
        int steps = 0;
        int chunkX = bx >> 4, chunkZ = bz >> 4;
        boolean loaded = level.getChunkSource().hasChunk(chunkX, chunkZ);
        while (distance < MAX_DISTANCE && steps++ < MAX_STEPS) {
            int axis;
            if (nx < ny && nx < nz) {
                bx += sx;
                distance = nx;
                nx += ddx;
                axis = 0;
            } else if (ny < nz) {
                by += sy;
                distance = ny;
                ny += ddy;
                axis = 1;
            } else {
                bz += sz;
                distance = nz;
                nz += ddz;
                axis = 2;
            }
            if (by < level.getMinY() || by > level.getMaxY()) {
                if (dy > 0) break;
                continue;
            }
            if ((bx >> 4) != chunkX || (bz >> 4) != chunkZ) {
                chunkX = bx >> 4;
                chunkZ = bz >> 4;
                loaded = level.getChunkSource().hasChunk(chunkX, chunkZ);
            }
            if (!loaded) continue;
            position.set(bx, by, bz);
            BlockState state = level.getBlockState(position);
            if (state.isAir()) continue;
            int color = blockColor(level, position, state);
            if (color == 0) continue;
            double hit = distance;
            Direction face = null;
            VoxelShape shape = state.getShape(level, position);
            if (shape != Shapes.block()) {
                if (!shape.isEmpty()) {
                    Vec3 start = new Vec3(ox, oy, oz);
                    BlockHitResult result = shape.clip(start, new Vec3(ox + dx * MAX_DISTANCE, oy + dy * MAX_DISTANCE, oz + dz * MAX_DISTANCE), position);
                    if (result == null) continue;
                    hit = result.getLocation().distanceTo(start);
                    face = result.getDirection();
                } else if (state.getFluidState().isEmpty()) {
                    continue;
                }
            }
            depth[index] = (float) hit;
            float shade;
            if (face == null) shade = axis == 1 ? 1 : axis == 0 ? 0.6f : 0.8f;
            else shade = switch (face) {
                case UP -> 1;
                case DOWN -> 0.5f;
                case NORTH, SOUTH -> 0.8f;
                default -> 0.6f;
            };
            float brightness = shade * (float) Math.max(0.25, 1 - hit / MAX_DISTANCE);
            int r = (int) (((color >> 16) & 255) * brightness);
            int g = (int) (((color >> 8) & 255) * brightness);
            int b = (int) ((color & 255) * brightness);
            return 0xFF000000 | r << 16 | g << 8 | b;
        }
        depth[index] = Float.MAX_VALUE;
        return sky(vertical);
    }

    private static int sky(double vertical) {
        if (vertical < 0) return GROUND;
        float t = (float) Math.min(1, vertical);
        int r = (int) (90 + 40 * (1 - t));
        int g = (int) (120 + 45 * (1 - t));
        int b = (int) (170 + 40 * (1 - t));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int blockColor(ClientLevel level, BlockPos position, BlockState state) {
        int map = state.getMapColor(level, position).col;
        if (map == 0) return 0;
        try {
            int tint;
            if (state.is(BlockTags.LEAVES)) tint = level.getBlockTint(position, BiomeColors.FOLIAGE_COLOR_RESOLVER);
            else if (state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.REPLACEABLE_BY_TREES)) tint = level.getBlockTint(position, BiomeColors.GRASS_COLOR_RESOLVER);
            else return map;
            int r = (((map >> 16) & 255) + ((tint >> 16) & 255)) / 2;
            int g = (((map >> 8) & 255) + ((tint >> 8) & 255)) / 2;
            int b = ((map & 255) + (tint & 255)) / 2;
            return r << 16 | g << 8 | b;
        } catch (Throwable t) {
            return map;
        }
    }
}
