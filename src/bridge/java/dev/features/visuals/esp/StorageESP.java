package dev.features.visuals.esp;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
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
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SpawnerBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

public class StorageESP extends Module {
    private static final int CHEST = 0, TRAPPED = 1, ENDER = 2, SHULKER = 3, BARREL = 4, HOPPER = 5, DISPENSER = 6, FURNACE = 7, SPAWNER = 8;
    private static final List<String> TYPES = List.of("Chests", "Trapped Chests", "Ender Chests", "Shulkers", "Barrels",
        "Hoppers", "Dispensers", "Furnaces", "Spawners");
    private static final int[] TYPE_COLORS = { 0xFFFFB347, 0xFFFF5A4A, 0xFFB46CFF, 0xFFE070FF, 0xFFC08A55,
        0xFF9AA3AD, 0xFFB8B8B8, 0xFFFF8C3A, 0xFF5EE8FF };
    private static final int REFRESH_TICKS = 10;
    private static final float FADE_TIME = 0.25f;

    private final MultiModeSetting types = add(new MultiModeSetting("Types", "Which containers are marked", TYPES,
        "Chests", "Trapped Chests", "Ender Chests", "Shulkers", "Barrels", "Spawners"));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away containers are marked, in blocks", 64, 16, 256, 8));
    private final ModeSetting colors = add(new ModeSetting("Colors", "Type: a color per kind of container. Theme: the client accent. Custom: one color",
        "Type", List.of("Type", "Theme", "Custom")));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFB0CB).visibleWhen(() -> colors.is("Custom")));
    private final BooleanSetting outline = add(new BooleanSetting("Outline", "A glowing line along the edges", true));
    private final NumberSetting lineWidth = add(new NumberSetting("Line Width", "How thick the outline is", 0.02, 0.005, 0.06, 0.005)
        .visibleWhen(outline::isEnabled));
    private final BooleanSetting fill = add(new BooleanSetting("Fill", "A translucent wash over the faces", true));
    private final NumberSetting fillOpacity = add(new NumberSetting("Fill Opacity", "How strong the wash over the faces is", 0.15, 0.02, 0.6, 0.01)
        .visibleWhen(fill::isEnabled));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Seen through blocks, not only in plain sight", true));
    private final BooleanSetting shulkerColors = add(new BooleanSetting("Shulker Colors", "Shulker boxes in their own dye color", true));

    private static final class Mark {
        double x0, y0, z0, x1, y1, z1;
        int kind;
        int dye;
        boolean alive;
        float shown;
    }

    private final Long2ObjectOpenHashMap<Mark> marks = new Long2ObjectOpenHashMap<>();
    private final List<Mark> list = new ArrayList<>();
    private int ticks;
    private long lastFrame;
    private final long start = System.currentTimeMillis();

    public StorageESP() {
        super("StorageESP", "Chests, shulkers and other containers marked through walls", Category.RENDER);
    }

    @Override
    protected void onEnable() {
        ticks = REFRESH_TICKS;
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        clear();
    }

    private void clear() {
        marks.clear();
        list.clear();
        lastFrame = 0;
    }

    private static int kindOf(Block block) {
        if (block instanceof TrappedChestBlock) return TRAPPED;
        if (block instanceof ChestBlock) return CHEST;
        if (block instanceof EnderChestBlock) return ENDER;
        if (block instanceof ShulkerBoxBlock) return SHULKER;
        if (block instanceof BarrelBlock) return BARREL;
        if (block instanceof HopperBlock) return HOPPER;
        if (block instanceof DispenserBlock) return DISPENSER;
        if (block instanceof AbstractFurnaceBlock) return FURNACE;
        if (block instanceof SpawnerBlock) return SPAWNER;
        return -1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++ticks < REFRESH_TICKS) return;
        ticks = 0;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        boolean[] wanted = new boolean[TYPES.size()];
        for (int i = 0; i < wanted.length; i++) wanted[i] = types.isEnabled(TYPES.get(i));
        for (Mark mark : list) mark.alive = false;

        double max = range.get();
        double maxSqr = max * max;
        Vec3 eye = mc.player.getEyePosition();
        int centerX = mc.player.blockPosition().getX() >> 4;
        int centerZ = mc.player.blockPosition().getZ() >> 4;
        int radius = (int) Math.ceil(max / 16) + 1;
        BlockPos.MutableBlockPos other = new BlockPos.MutableBlockPos();
        for (int cx = centerX - radius; cx <= centerX + radius; cx++) {
            for (int cz = centerZ - radius; cz <= centerZ + radius; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    BlockPos pos = entity.getBlockPos();
                    BlockState state = entity.getBlockState();
                    int kind = kindOf(state.getBlock());
                    if (kind < 0 || !wanted[kind]) continue;
                    if (eye.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > maxSqr) continue;
                    AABB box = bounds(level, pos, state);
                    if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                        Direction toOther = ChestBlock.getConnectedDirection(state);
                        other.setWithOffset(pos, toOther);
                        BlockState otherState = level.getBlockState(other);
                        if (otherState.getBlock() == state.getBlock() && otherState.hasProperty(ChestBlock.TYPE)
                            && otherState.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                            && ChestBlock.getConnectedDirection(otherState) == toOther.getOpposite()) {
                            if (other.asLong() < pos.asLong()) continue;
                            box = box.minmax(bounds(level, other, otherState));
                        }
                    }
                    Mark mark = marks.get(pos.asLong());
                    if (mark == null) {
                        mark = new Mark();
                        marks.put(pos.asLong(), mark);
                        list.add(mark);
                    }
                    mark.alive = true;
                    mark.kind = kind;
                    mark.dye = kind == SHULKER && state.getBlock() instanceof ShulkerBoxBlock shulker ? dyeColor(shulker.getColor()) : 0;
                    mark.x0 = box.minX;
                    mark.y0 = box.minY;
                    mark.z0 = box.minZ;
                    mark.x1 = box.maxX;
                    mark.y1 = box.maxY;
                    mark.z1 = box.maxZ;
                }
            }
        }
        marks.values().removeIf(mark -> !mark.alive && mark.shown <= 0);
        list.removeIf(mark -> !mark.alive && mark.shown <= 0);
    }

    private static AABB bounds(ClientLevel level, BlockPos pos, BlockState state) {
        VoxelShape shape = state.getShape(level, pos);
        AABB local = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
        return local.move(pos);
    }

    private static int dyeColor(DyeColor dye) {
        if (dye == null) return TYPE_COLORS[SHULKER];
        return 0xFF000000 | dye.getTextureDiffuseColor();
    }

    private int colorOf(Mark mark) {
        if (mark.kind == SHULKER && shulkerColors.isEnabled()) return mark.dye;
        return switch (colors.get()) {
            case "Theme" -> dev.ui.kit.Theme.accentNow();
            case "Custom" -> Color.withAlpha(color.getColor(), 255);
            default -> TYPE_COLORS[mark.kind];
        };
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (list.isEmpty()) return;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float step = delta / FADE_TIME;
        float time = (System.currentTimeMillis() - start) / 1000f;
        float breath = (float) (0.88 + 0.12 * Math.sin(time * 2.6));

        World3D.Mesh mesh = event.world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        double camX = camera.x, camY = camera.y, camZ = camera.z;
        double max = range.get();
        double width = lineWidth.get();
        float fillAlpha = fillOpacity.getFloat();
        for (int i = 0, size = list.size(); i < size; i++) {
            Mark mark = list.get(i);
            mark.shown = Math.clamp(mark.shown + (mark.alive ? step : -step), 0, 1);
            if (mark.shown <= 0) continue;
            double cx = (mark.x0 + mark.x1) * 0.5 - camX;
            double cy = (mark.y0 + mark.y1) * 0.5 - camY;
            double cz = (mark.z0 + mark.z1) * 0.5 - camZ;
            float fade = BoxFx.distanceFade(cx * cx + cy * cy + cz * cz, max);
            float shown = mark.shown * mark.shown * (3 - 2 * mark.shown);
            float alpha = fade * shown * breath;
            if (alpha <= 0.004f) continue;
            int base = colorOf(mark);
            double x0 = mark.x0 - 0.002, y0 = mark.y0 - 0.002, z0 = mark.z0 - 0.002;
            double x1 = mark.x1 + 0.002, y1 = mark.y1 + 0.002, z1 = mark.z1 + 0.002;
            if (fill.isEnabled()) {
                BoxFx.faces(mesh, x0, y0, z0, x1, y1, z1, BoxFx.ALL_FACES, Color.withAlpha(base, fillAlpha * alpha));
            }
            if (outline.isEnabled()) {
                int core = Color.withAlpha(Color.lerp(base, 0xFFFFFFFF, 0.3f), 0.95f * alpha);
                int glow = Color.withAlpha(base, 0.22f * alpha);
                BoxFx.edges(mesh, camX, camY, camZ, x0, y0, z0, x1, y1, z1, BoxFx.ALL_EDGES, width, glow, core);
            }
        }
        mesh.submit();
    }
}
