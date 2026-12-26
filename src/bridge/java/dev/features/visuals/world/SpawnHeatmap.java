package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Arrays;
import java.util.List;

public class SpawnHeatmap extends Module {
    private static final int SWEEP_TICKS = 10;
    private static final double LIFT = 0.015;
    private static final int NIGHT_DARKEN = 11;
    private static final int THUNDER_DARKEN = 10;

    private static final VoxelShape FEET_BOX = Shapes.box(0.2, 0, 0.2, 0.8, 1, 0.8);
    private static final VoxelShape HEAD_BOX = Shapes.box(0.2, 0, 0.2, 0.8, 0.95, 0.8);

    private static final byte NOW = 1;
    private static final byte NIGHT = 2;

    private final NumberSetting range = add(new NumberSetting("Range", "How far around you spots are shown, in blocks", 24, 8, 48, 1));
    private final NumberSetting height = add(new NumberSetting("Height", "How many blocks above and below your feet are checked", 12, 4, 32, 1));
    private final BooleanSetting showNight = add(new BooleanSetting("Show Night", "Also mark sky-lit spots that only become dangerous at night or in a storm", true));
    private final ModeSetting style = add(new ModeSetting("Style", "Tiles: soft glowing squares. Crosses: an X on every spot, like the classic light overlay",
        "Tiles", List.of("Tiles", "Crosses")));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "How strong the marks are", 0.6, 0.1, 1, 0.05));
    private final BooleanSetting pulse = add(new BooleanSetting("Pulse", "Spots that can spawn right now breathe with a slow wave running across the floor", true));
    private final ColorSetting dangerColor = add(new ColorSetting("Danger Color", "Spots where a monster can spawn right now", 0xFFFF3046));
    private final ColorSetting nightColor = add(new ColorSetting("Night Color", "Spots that are safe now but spawn at night", 0xFFFFC233).visibleWhen(showNight::isEnabled));

    private static final class Spots {
        int size;
        int[] x = new int[256];
        int[] z = new int[256];
        float[] y = new float[256];
        byte[] kind = new byte[256];

        void add(int bx, double surface, int bz, byte k) {
            if (size == x.length) {
                int grown = size * 2;
                x = Arrays.copyOf(x, grown);
                z = Arrays.copyOf(z, grown);
                y = Arrays.copyOf(y, grown);
                kind = Arrays.copyOf(kind, grown);
            }
            x[size] = bx;
            z[size] = bz;
            y[size] = (float) surface;
            kind[size] = k;
            size++;
        }
    }

    private Spots shown = new Spots();
    private Spots building = new Spots();

    private int sweepX, sweepY, sweepZ, sweepRadius, sweepHeight, sweepColumn = -1;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final long start = System.currentTimeMillis();

    public SpawnHeatmap() {
        super("SpawnHeatmap", "Shows every spot where hostile mobs can spawn", Category.RENDER);
    }

    @Override
    protected void onDisable() {
        shown.size = 0;
        building.size = 0;
        sweepColumn = -1;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        onDisable();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        onDisable();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        if (sweepColumn < 0) {
            BlockPos feet = mc.player.blockPosition();
            sweepX = feet.getX();
            sweepY = feet.getY();
            sweepZ = feet.getZ();
            sweepRadius = range.getInt();
            sweepHeight = height.getInt();
            sweepColumn = 0;
            building.size = 0;
        }

        int side = sweepRadius * 2 + 1;
        int total = side * side;
        int end = Math.min(total, sweepColumn + Math.max(64, total / SWEEP_TICKS));
        Light light = Light.of(level);
        int minY = Math.max(level.getMinY() + 1, sweepY - sweepHeight);
        int maxY = Math.min(level.getMaxY() - 1, sweepY + sweepHeight);
        long radiusSq = (long) sweepRadius * sweepRadius;
        for (int column = sweepColumn; column < end; column++) {
            int dx = column % side - sweepRadius;
            int dz = column / side - sweepRadius;
            if ((long) dx * dx + (long) dz * dz > radiusSq) continue;
            scanColumn(level, light, sweepX + dx, sweepZ + dz, minY, maxY);
        }
        sweepColumn = end;

        if (sweepColumn >= total) {
            Spots done = building;
            building = shown;
            shown = done;
            sweepColumn = -1;
        }
    }

    private record Light(int blockLimit, int lightTest, int darkenNow, boolean hasSky) {
        static Light of(ClientLevel level) {
            DimensionType dimension = level.dimensionType();
            int darken = level.isThundering() ? THUNDER_DARKEN : level.getSkyDarken();
            return new Light(dimension.monsterSpawnBlockLightLimit(), dimension.monsterSpawnLightTest().maxInclusive(), darken, dimension.hasSkyLight());
        }
    }

    private void scanColumn(ClientLevel level, Light light, int x, int z, int minY, int maxY) {
        if (!level.getWorldBorder().isWithinBounds(x, z)) return;
        BlockState head = level.getBlockState(pos.set(x, maxY + 1, z));
        BlockState feet = level.getBlockState(pos.set(x, maxY, z));
        boolean headFree = emptyFor(level, head, x, maxY + 1, z, HEAD_BOX);
        boolean feetFree = emptyFor(level, feet, x, maxY, z, FEET_BOX);
        for (int y = maxY; y >= minY; y--) {
            BlockState ground = level.getBlockState(pos.set(x, y - 1, z));
            boolean groundFree = emptyFor(level, ground, x, y - 1, z, FEET_BOX);
            if (feetFree && headFree && ground.isValidSpawn(level, pos.set(x, y - 1, z), EntityTypes.ZOMBIE)) {
                byte kind = classify(level, light, x, y, z);
                if (kind != 0) {
                    double top = ground.getCollisionShape(level, pos.set(x, y - 1, z)).max(Direction.Axis.Y);
                    building.add(x, y - 1 + top, z, kind);
                }
            }
            headFree = feetFree;
            feetFree = groundFree;
        }
    }

    private boolean emptyFor(ClientLevel level, BlockState state, int x, int y, int z, VoxelShape body) {
        if (state.isAir()) return true;
        pos.set(x, y, z);
        if (!NaturalSpawner.isValidEmptySpawnBlock(level, pos, state, state.getFluidState(), EntityTypes.ZOMBIE)) return false;
        VoxelShape shape = state.getCollisionShape(level, pos);
        return shape.isEmpty() || !Shapes.joinIsNotEmpty(shape, body, BooleanOp.AND);
    }

    private byte classify(ClientLevel level, Light light, int x, int y, int z) {
        pos.set(x, y, z);
        if (light.blockLimit < 15 && level.getBrightness(LightLayer.BLOCK, pos) > light.blockLimit) return 0;
        if (level.getRawBrightness(pos, light.darkenNow) <= light.lightTest) return NOW;
        if (!light.hasSky || !showNight.isEnabled()) return 0;
        return level.getRawBrightness(pos, Math.max(NIGHT_DARKEN, light.darkenNow)) <= light.lightTest ? NIGHT : 0;
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Spots spots = shown;
        if (spots.size == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        Vec3 eye = mc.player.getPosition(event.partialTicks);
        double px = eye.x, pz = eye.z;
        float time = (System.currentTimeMillis() - start) / 1000f;
        double far = range.get();
        double fadeFrom = far * 0.7;
        float strength = opacity.getFloat();
        int danger = Color.withAlpha(dangerColor.getColor(), 255);
        int night = Color.withAlpha(nightColor.getColor(), 255);
        boolean showNightNow = showNight.isEnabled();
        boolean tiles = style.is("Tiles");
        boolean breathe = pulse.isEnabled();

        World3D.Mesh fill = event.world.mesh(World3D.Layer.FILL);
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        for (int i = 0; i < spots.size; i++) {
            byte kind = spots.kind[i];
            if (kind == NIGHT && !showNightNow) continue;
            int bx = spots.x[i], bz = spots.z[i];
            double cx = bx + 0.5 - px, cz = bz + 0.5 - pz;
            double dist = Math.sqrt(cx * cx + cz * cz);
            if (dist > far) continue;

            float alpha = strength;
            if (dist > fadeFrom) alpha *= (float) smooth(1 - (dist - fadeFrom) / (far - fadeFrom));
            int base;
            if (kind == NOW) {
                base = danger;
                if (breathe) alpha *= 0.72f + 0.28f * (float) Math.sin(time * 3.2f - dist * 0.45f + (bx * 0.9f + bz * 1.3f) * 0.15f);
            } else {
                base = night;
                alpha *= 0.7f;
            }
            if (alpha <= 0.01f) continue;

            double y = spots.y[i] + LIFT;
            if (tiles) drawTile(fill, glow, bx, y, bz, base, alpha, kind == NOW);
            else drawCross(fill, glow, bx, y, bz, base, alpha, kind == NOW);
        }
        fill.submit();
        glow.submit();
    }

    private static void drawTile(World3D.Mesh fill, World3D.Mesh glow, int bx, double y, int bz, int base, float alpha, boolean hot) {
        double inner = 0.17, rim = 0.1, outer = 0.02;
        int core = Color.withAlpha(base, alpha * 0.38f);
        int edge = Color.withAlpha(Color.lerp(base, 0xFFFFFFFF, 0.2f), alpha * 0.85f);
        int clear = Color.withAlpha(base, 0);

        square(fill, bx, y, bz, inner, core);
        ring(fill, bx, y, bz, inner, core, rim, edge);
        ring(fill, bx, y, bz, rim, edge, outer, clear);
        if (hot) {
            int light = Color.withAlpha(base, alpha * 0.35f);
            ring(glow, bx, y, bz, inner, Color.withAlpha(base, 0), rim, light);
            ring(glow, bx, y, bz, rim, light, outer, Color.withAlpha(base, 0));
        }
    }

    private static void drawCross(World3D.Mesh fill, World3D.Mesh glow, int bx, double y, int bz, int base, float alpha, boolean hot) {
        int line = Color.withAlpha(Color.lerp(base, 0xFFFFFFFF, 0.15f), alpha);
        int clear = Color.withAlpha(base, 0);
        double lo = 0.14, hi = 0.86, w = 0.07;
        stroke(fill, bx + lo, bz + lo, bx + hi, bz + hi, y, w, line, clear);
        stroke(fill, bx + lo, bz + hi, bx + hi, bz + lo, y, w, line, clear);
        if (hot) {
            int light = Color.withAlpha(base, alpha * 0.4f);
            stroke(glow, bx + lo, bz + lo, bx + hi, bz + hi, y, w * 2.2, light, clear);
            stroke(glow, bx + lo, bz + hi, bx + hi, bz + lo, y, w * 2.2, light, clear);
        }
    }

    private static void stroke(World3D.Mesh mesh, double ax, double az, double bx, double bz, double y, double width, int middle, int side) {
        double dx = bx - ax, dz = bz - az;
        double len = Math.sqrt(dx * dx + dz * dz);
        double nx = -dz / len * width, nz = dx / len * width;
        mesh.quad(ax, y, az, middle, bx, y, bz, middle, bx + nx, y, bz + nz, side, ax + nx, y, az + nz, side);
        mesh.quad(ax - nx, y, az - nz, side, bx - nx, y, bz - nz, side, bx, y, bz, middle, ax, y, az, middle);
    }

    private static void square(World3D.Mesh mesh, int bx, double y, int bz, double inset, int color) {
        double x0 = bx + inset, x1 = bx + 1 - inset, z0 = bz + inset, z1 = bz + 1 - inset;
        mesh.quad(x0, y, z0, color, x0, y, z1, color, x1, y, z1, color, x1, y, z0, color);
    }

    private static void ring(World3D.Mesh mesh, int bx, double y, int bz, double a, int ca, double b, int cb) {
        double ax0 = bx + a, ax1 = bx + 1 - a, az0 = bz + a, az1 = bz + 1 - a;
        double bx0 = bx + b, bx1 = bx + 1 - b, bz0 = bz + b, bz1 = bz + 1 - b;
        mesh.quad(ax0, y, az0, ca, bx0, y, bz0, cb, bx0, y, bz1, cb, ax0, y, az1, ca);
        mesh.quad(ax0, y, az1, ca, bx0, y, bz1, cb, bx1, y, bz1, cb, ax1, y, az1, ca);
        mesh.quad(ax1, y, az1, ca, bx1, y, bz1, cb, bx1, y, bz0, cb, ax1, y, az0, ca);
        mesh.quad(ax1, y, az0, ca, bx1, y, bz0, cb, bx0, y, bz0, cb, ax0, y, az0, ca);
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
