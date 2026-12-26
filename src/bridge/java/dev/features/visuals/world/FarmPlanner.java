package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.BoxFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.hud.HudStyle;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

public class FarmPlanner extends Module {
    private static final int RIPE = 0, GROWING = 1, EMPTY = 2;
    private static final int REFRESH_TICKS = 10;
    private static final int VERTICAL = 5;
    private static final float FADE_TIME = 0.3f;
    private static final double LABEL_RANGE = 12;
    private static final int CARD = 0xF209090A;

    private final NumberSetting range = add(new NumberSetting("Range", "How far around you crops are looked at, in blocks", 16, 4, 32, 1));
    private final BooleanSetting showRipe = add(new BooleanSetting("Show Ripe", "Ripe crops shine with a green glint and twinkle", true));
    private final BooleanSetting showGrowing = add(new BooleanSetting("Show Growing", "Growing crops tint their soil from amber to green as they grow", true));
    private final BooleanSetting timers = add(new BooleanSetting("Timers", "A pill over the nearest growing crops with a progress ring, the stage and the time until ripe", true)
        .visibleWhen(showGrowing::isEnabled));
    private final NumberSetting maxLabels = add(new NumberSetting("Max Labels", "How many timer pills are shown at most, the nearest first", 8, 1, 30, 1)
        .visibleWhen(() -> showGrowing.isEnabled() && timers.isEnabled()));
    private final BooleanSetting showEmpty = add(new BooleanSetting("Show Empty", "Empty farmland gets a breathing frame so you see where to plant", true));
    private final BooleanSetting summary = add(new BooleanSetting("Summary Card", "A card at the top counting ripe, growing and empty plots while you stand in a field", true));
    private final NumberSetting tickSpeed = add(new NumberSetting("Tick Speed", "The randomTickSpeed game rule of the server, the timers are worked out from it", 3, 1, 30, 1));
    private final ColorSetting ripeColor = add(new ColorSetting("Ripe Color", "", 0xFF5CFF8D));
    private final ColorSetting growColor = add(new ColorSetting("Growing Color", "", 0xFFFFC14D));
    private final ColorSetting emptyColor = add(new ColorSetting("Empty Color", "", 0xFF5AB8FF));

    private static final class Spot {
        int kind;
        int x, y, z;
        int age, maxAge;
        double chance;
        double seconds;
        double x0, y0, z0, x1, y1, z1;
        double ground;
        double distance;
        float phase;
        boolean alive;
        float shown;

        float progress() {
            return maxAge <= 0 ? 1 : Math.min(1, age / (float) maxAge);
        }
    }

    private final Long2ObjectOpenHashMap<Spot> spots = new Long2ObjectOpenHashMap<>();
    private final List<Spot> list = new ArrayList<>();
    private final List<Spot> nearby = new ArrayList<>();
    private int ripeCount, growingCount, emptyCount;
    private double slowest;
    private double nearest = Double.MAX_VALUE;
    private int ticks;
    private long lastFrame;
    private long lastHudFrame;
    private final long start = System.currentTimeMillis();

    private final Animation appear = new Animation(0);
    private final Animation ripeShown = new Animation(0);
    private final Animation growingShown = new Animation(0);
    private final Animation emptyShown = new Animation(0);
    private final float[] point = new float[3];
    private final float[] placed = new float[64];

    public FarmPlanner() {
        super("FarmPlanner", "Ripe crops glint, growing ones show a timer, empty farmland is marked", Category.RENDER);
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
        spots.clear();
        list.clear();
        nearby.clear();
        ripeCount = growingCount = emptyCount = 0;
        nearest = Double.MAX_VALUE;
        lastFrame = 0;
        lastHudFrame = 0;
        appear.set(0);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++ticks < REFRESH_TICKS) return;
        ticks = 0;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;

        for (int i = 0, size = list.size(); i < size; i++) list.get(i).alive = false;
        ripeCount = growingCount = emptyCount = 0;
        slowest = 0;
        nearest = Double.MAX_VALUE;
        nearby.clear();

        double px = mc.player.getX(), pz = mc.player.getZ();
        BlockPos feet = mc.player.blockPosition();
        int radius = range.getInt();
        double maxSqr = (radius + 0.5) * (radius + 0.5);
        int speed = tickSpeed.getInt();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = feet.getX() + dx, z = feet.getZ() + dz;
                double hx = x + 0.5 - px, hz = z + 0.5 - pz;
                double distSqr = hx * hx + hz * hz;
                if (distSqr > maxSqr) continue;
                for (int dy = -VERTICAL; dy <= VERTICAL; dy++) {
                    pos.set(x, feet.getY() + dy, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    classify(level, pos, state, Math.sqrt(distSqr), speed);
                }
            }
        }
        nearby.sort((a, b) -> Double.compare(a.distance, b.distance));
        spots.values().removeIf(spot -> !spot.alive && spot.shown <= 0);
        list.removeIf(spot -> !spot.alive && spot.shown <= 0);
    }

    private void classify(ClientLevel level, BlockPos.MutableBlockPos pos, BlockState state, double distance, int speed) {
        Block block = state.getBlock();
        if (block == Blocks.WHEAT || block == Blocks.CARROTS || block == Blocks.POTATOES || block == Blocks.BEETROOTS) {
            CropBlock crop = (CropBlock) block;
            double chance = level.getRawBrightness(pos, 0) >= 9 ? 1.0 / ((int) (25.0F / growthSpeed(level, pos, block)) + 1) : 0;
            if (block == Blocks.BEETROOTS) chance *= 2.0 / 3.0;
            plant(level, pos, state, crop.getAge(state), crop.getMaxAge(), chance, distance, speed);
        } else if (block == Blocks.NETHER_WART) {
            plant(level, pos, state, state.getValue(NetherWartBlock.AGE), NetherWartBlock.MAX_AGE, 0.1, distance, speed);
        } else if (block == Blocks.SWEET_BERRY_BUSH) {
            double chance = level.getRawBrightness(pos.above(), 0) >= 9 ? 0.2 : 0;
            plant(level, pos, state, state.getValue(SweetBerryBushBlock.AGE), SweetBerryBushBlock.MAX_AGE, chance, distance, speed);
        } else if (block == Blocks.COCOA) {
            plant(level, pos, state, state.getValue(CocoaBlock.AGE), CocoaBlock.MAX_AGE, 0.2, distance, speed);
        } else if (block == Blocks.MELON_STEM || block == Blocks.PUMPKIN_STEM) {
            int age = state.getValue(StemBlock.AGE);
            if (age >= StemBlock.MAX_AGE) return;
            double chance = level.getRawBrightness(pos, 0) >= 9 ? 1.0 / ((int) (25.0F / growthSpeed(level, pos, block)) + 1) : 0;
            plant(level, pos, state, age, StemBlock.MAX_AGE, chance, distance, speed);
        } else if (block instanceof AttachedStemBlock) {
            Direction facing = state.getValue(AttachedStemBlock.FACING);
            BlockPos fruit = pos.relative(facing);
            BlockState fruitState = level.getBlockState(fruit);
            if (!fruitState.is(Blocks.MELON) && !fruitState.is(Blocks.PUMPKIN)) return;
            Spot spot = touch(fruit.asLong());
            if (spot == null) return;
            spot.kind = RIPE;
            spot.age = spot.maxAge = 1;
            spot.chance = 0;
            spot.seconds = 0;
            place(spot, level, fruit, fruitState, distance);
            spot.ground = Double.NaN;
            ripeCount++;
        } else if (block == Blocks.FARMLAND) {
            BlockPos above = pos.above();
            if (!level.getBlockState(above).isAir()) return;
            Spot spot = touch(above.asLong());
            if (spot == null) return;
            spot.kind = EMPTY;
            spot.age = 0;
            spot.maxAge = 1;
            spot.chance = 0;
            spot.seconds = Double.POSITIVE_INFINITY;
            spot.x = above.getX();
            spot.y = above.getY();
            spot.z = above.getZ();
            spot.x0 = spot.x;
            spot.z0 = spot.z;
            spot.x1 = spot.x + 1;
            spot.z1 = spot.z + 1;
            spot.ground = soilTop(level, pos, state);
            spot.y0 = spot.y1 = spot.ground;
            spot.distance = distance;
            nearest = Math.min(nearest, distance);
            emptyCount++;
        }
    }

    private void plant(ClientLevel level, BlockPos pos, BlockState state, int age, int maxAge, double chance, double distance, int speed) {
        Spot spot = touch(pos.asLong());
        if (spot == null) return;
        spot.age = Math.min(age, maxAge);
        spot.maxAge = maxAge;
        spot.chance = chance;
        place(spot, level, pos, state, distance);
        BlockPos below = pos.below();
        BlockState soil = level.getBlockState(below);
        spot.ground = soil.is(Blocks.FARMLAND) || soil.is(Blocks.SOUL_SAND) || soil.is(BlockTags.DIRT) ? soilTop(level, below, soil) : Double.NaN;
        if (age >= maxAge) {
            spot.kind = RIPE;
            spot.seconds = 0;
            ripeCount++;
        } else {
            spot.kind = GROWING;
            spot.seconds = secondsToRipe(maxAge - age, chance, speed);
            growingCount++;
            if (Double.isFinite(spot.seconds)) slowest = Math.max(slowest, spot.seconds);
            nearby.add(spot);
        }
    }

    private Spot touch(long key) {
        Spot spot = spots.get(key);
        if (spot == null) {
            spot = new Spot();
            long h = key * 0x9E3779B97F4A7C15L;
            spot.phase = (float) ((h >>> 40) / (double) (1L << 24) * Math.PI * 2);
            spots.put(key, spot);
            list.add(spot);
        } else if (spot.alive) {
            return null;
        }
        spot.alive = true;
        return spot;
    }

    private void place(Spot spot, ClientLevel level, BlockPos pos, BlockState state, double distance) {
        spot.x = pos.getX();
        spot.y = pos.getY();
        spot.z = pos.getZ();
        VoxelShape shape = state.getShape(level, pos);
        AABB box = (shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds()).move(pos);
        spot.x0 = box.minX;
        spot.y0 = box.minY;
        spot.z0 = box.minZ;
        spot.x1 = box.maxX;
        spot.y1 = Math.max(box.maxY, box.minY + 0.2);
        spot.z1 = box.maxZ;
        spot.distance = distance;
        nearest = Math.min(nearest, distance);
    }

    private static double soilTop(ClientLevel level, BlockPos pos, BlockState state) {
        VoxelShape shape = state.getShape(level, pos);
        return pos.getY() + (shape.isEmpty() ? 1 : shape.bounds().maxY);
    }

    private static float growthSpeed(ClientLevel level, BlockPos pos, Block type) {
        float speed = 1.0F;
        BlockPos below = pos.below();
        for (int xx = -1; xx <= 1; xx++) {
            for (int zz = -1; zz <= 1; zz++) {
                float blockSpeed = 0.0F;
                BlockState soil = level.getBlockState(below.offset(xx, 0, zz));
                if (soil.is(BlockTags.GROWS_CROPS)) {
                    blockSpeed = soil.getValueOrElse(FarmlandBlock.MOISTURE, 0) > 0 ? 3.0F : 1.0F;
                }
                if (xx != 0 || zz != 0) blockSpeed /= 4.0F;
                speed += blockSpeed;
            }
        }
        BlockPos north = pos.north(), south = pos.south(), west = pos.west(), east = pos.east();
        boolean horizontal = level.getBlockState(west).is(type) || level.getBlockState(east).is(type);
        boolean vertical = level.getBlockState(north).is(type) || level.getBlockState(south).is(type);
        if (horizontal && vertical) {
            speed /= 2.0F;
        } else if (level.getBlockState(west.north()).is(type) || level.getBlockState(east.north()).is(type)
            || level.getBlockState(east.south()).is(type) || level.getBlockState(west.south()).is(type)) {
            speed /= 2.0F;
        }
        return speed;
    }

    private static double secondsToRipe(int stages, double chance, int speed) {
        if (chance <= 0 || speed <= 0) return Double.POSITIVE_INFINITY;
        return stages * (4096.0 / (speed * chance)) / 20.0;
    }

    private static String formatTime(double seconds) {
        if (!Double.isFinite(seconds)) return "needs light";
        long t = Math.max(1, Math.round(seconds));
        if (t < 60) return "~" + t + "s";
        if (t < 600) return "~" + t / 60 + "m " + t % 60 + "s";
        if (t < 3600) return "~" + t / 60 + "m";
        return "~" + t / 3600 + "h " + (t % 3600) / 60 + "m";
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        if (list.isEmpty()) return;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float step = delta / FADE_TIME;
        float time = (System.currentTimeMillis() - start) / 1000f;

        World3D.Mesh mesh = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        double max = range.get() + 1;
        int ripe = Color.withAlpha(ripeColor.getColor(), 255);
        int grow = Color.withAlpha(growColor.getColor(), 255);
        int empty = Color.withAlpha(emptyColor.getColor(), 255);
        for (int i = 0, size = list.size(); i < size; i++) {
            Spot spot = list.get(i);
            spot.shown = Math.clamp(spot.shown + (spot.alive ? step : -step), 0, 1);
            if (spot.shown <= 0) continue;
            double cx = (spot.x0 + spot.x1) * 0.5, cz = (spot.z0 + spot.z1) * 0.5;
            double ox = cx - camera.x, oy = spot.y + 0.5 - camera.y, oz = cz - camera.z;
            float shown = spot.shown * spot.shown * (3 - 2 * spot.shown);
            float alpha = BoxFx.distanceFade(ox * ox + oy * oy + oz * oz, max) * shown;
            if (alpha <= 0.004f) continue;
            switch (spot.kind) {
                case RIPE -> { if (showRipe.isEnabled()) drawRipe(mesh, camera, spot, ripe, alpha, time); }
                case GROWING -> { if (showGrowing.isEnabled()) drawGrowing(mesh, spot, grow, ripe, alpha, time); }
                default -> { if (showEmpty.isEnabled()) drawEmpty(mesh, spot, empty, alpha, time); }
            }
        }
        mesh.submit();
    }

    private void drawRipe(World3D.Mesh mesh, Vec3 camera, Spot spot, int base, float alpha, float time) {
        float breath = 0.78f + 0.22f * (float) Math.sin(time * 3 + spot.phase);
        float a = alpha * breath;
        double x0 = spot.x0 - 0.003, y0 = spot.y0 - 0.003, z0 = spot.z0 - 0.003;
        double x1 = spot.x1 + 0.003, y1 = spot.y1 + 0.003, z1 = spot.z1 + 0.003;
        BoxFx.faces(mesh, x0, y0, z0, x1, y1, z1, BoxFx.ALL_FACES, Color.withAlpha(base, 0.06f * a));
        BoxFx.edges(mesh, camera.x, camera.y, camera.z, x0, y0, z0, x1, y1, z1, BoxFx.ALL_EDGES, 0.016,
            Color.withAlpha(base, 0.2f * a), Color.withAlpha(Color.lerp(base, 0xFFFFFFFF, 0.35f), 0.85f * a));

        double cx = (spot.x0 + spot.x1) * 0.5, cz = (spot.z0 + spot.z1) * 0.5;
        if (!Double.isNaN(spot.ground)) halo(mesh, cx, spot.ground + 0.004, cz, 0.75, Color.withAlpha(base, 0.28f * a));

        float twinkle = (float) Math.sin(time * 1.7 + spot.phase * 3);
        if (twinkle > 0.35f) {
            float t = (twinkle - 0.35f) / 0.65f;
            t = t * t * (3 - 2 * t);
            double bob = Math.sin(time * 2 + spot.phase) * 0.05;
            Vec3 center = new Vec3(cx, spot.y1 + 0.28 + bob, cz);
            star(mesh, camera, center, 0.2 * t, time * 40 + spot.phase * 57, Color.lerp(base, 0xFFFFFFFF, 0.55f), alpha * t);
        }
    }

    private void drawGrowing(World3D.Mesh mesh, Spot spot, int grow, int ripe, float alpha, float time) {
        if (Double.isNaN(spot.ground)) return;
        float progress = spot.progress();
        int color = Color.lerp(grow, ripe, progress * progress);
        double y = spot.ground + 0.004;
        double inset = 0.08;
        double x0 = spot.x + inset, z0 = spot.z + inset, x1 = spot.x + 1 - inset, z1 = spot.z + 1 - inset;
        flat(mesh, x0, z0, x1, z1, y, Color.withAlpha(color, (0.06f + 0.1f * progress) * alpha));
        frame(mesh, x0, z0, x1, z1, y + 0.001, 0.035, progress, Color.withAlpha(color, 0.55f * alpha), Color.withAlpha(color, 0.1f * alpha));
    }

    private void drawEmpty(World3D.Mesh mesh, Spot spot, int base, float alpha, float time) {
        float wave = 0.55f + 0.45f * (float) Math.sin(time * 2.4 - (spot.x + spot.z) * 0.45);
        double y = spot.ground + 0.004;
        double inset = 0.12;
        double x0 = spot.x + inset, z0 = spot.z + inset, x1 = spot.x + 1 - inset, z1 = spot.z + 1 - inset;
        flat(mesh, x0, z0, x1, z1, y, Color.withAlpha(base, 0.05f * alpha * wave));
        frame(mesh, x0, z0, x1, z1, y + 0.001, 0.04, 1, Color.withAlpha(base, 0.6f * alpha * wave), 0);
        double cx = spot.x + 0.5, cz = spot.z + 0.5, arm = 0.14, w = 0.025;
        int plus = Color.withAlpha(Color.lerp(base, 0xFFFFFFFF, 0.3f), 0.75f * alpha * wave);
        flat(mesh, cx - arm, cz - w, cx + arm, cz + w, y + 0.002, plus);
        flat(mesh, cx - w, cz - arm, cx + w, cz - w, y + 0.002, plus);
        flat(mesh, cx - w, cz + w, cx + w, cz + arm, y + 0.002, plus);
    }

    private static void flat(World3D.Mesh mesh, double x0, double z0, double x1, double z1, double y, int color) {
        mesh.quad(x0, y, z0, color, x1, y, z0, color, x1, y, z1, color, x0, y, z1, color);
    }

    private static void frame(World3D.Mesh mesh, double x0, double z0, double x1, double z1, double y, double width, float fill, int color, int rest) {
        double[][] sides = {{x0, z0, x1, z0}, {x1, z0, x1, z1}, {x1, z1, x0, z1}, {x0, z1, x0, z0}};
        for (int i = 0; i < 4; i++) {
            float part = Math.clamp(fill * 4 - i, 0, 1);
            double[] s = sides[i];
            if (part > 0) strip(mesh, s[0], s[1], s[0] + (s[2] - s[0]) * part, s[1] + (s[3] - s[1]) * part, y, width, color);
            if (part < 1 && Color.alpha(rest) > 0) strip(mesh, s[0] + (s[2] - s[0]) * part, s[1] + (s[3] - s[1]) * part, s[2], s[3], y, width, rest);
        }
    }

    private static void strip(World3D.Mesh mesh, double ax, double az, double bx, double bz, double y, double width, int color) {
        double h = width / 2;
        flat(mesh, Math.min(ax, bx) - h, Math.min(az, bz) - h, Math.max(ax, bx) + h, Math.max(az, bz) + h, y, color);
    }

    private static void halo(World3D.Mesh mesh, double cx, double y, double cz, double radius, int color) {
        int clear = Color.withAlpha(color, 0);
        double[] xs = {cx - radius, cx + radius, cx + radius, cx - radius};
        double[] zs = {cz - radius, cz - radius, cz + radius, cz + radius};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            mesh.triangle(cx, y, cz, color, xs[i], y, zs[i], clear, xs[j], y, zs[j], clear);
        }
    }

    private static void star(World3D.Mesh mesh, Vec3 camera, Vec3 center, double size, double spin, int color, float alpha) {
        if (size <= 0.001 || alpha <= 0.004f) return;
        double tx = camera.x - center.x, ty = camera.y - center.y, tz = camera.z - center.z;
        double length = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (length < 1.0e-6) return;
        tx /= length;
        ty /= length;
        tz /= length;
        double rx = -tz, rz = tx;
        double rl = Math.sqrt(rx * rx + rz * rz);
        if (rl < 1.0e-6) return;
        rx /= rl;
        rz /= rl;
        double ux = -rz * ty, uy = rz * tx - rx * tz, uz = rx * ty;
        int core = Color.withAlpha(color, alpha);
        int clear = Color.withAlpha(color, 0);
        double angle = Math.toRadians(spin % 360);
        for (int i = 0; i < 8; i++) {
            double a = angle + i * Math.PI / 4;
            double len = (i % 2 == 0 ? 1 : 0.45) * size;
            double width = size * 0.12;
            double dx = Math.cos(a), dy = Math.sin(a);
            double rayX = rx * dx + ux * dy, rayY = uy * dy, rayZ = rz * dx + uz * dy;
            double sideX = -rx * dy + ux * dx, sideY = uy * dx, sideZ = -rz * dy + uz * dx;
            mesh.triangle(center.x + sideX * width, center.y + sideY * width, center.z + sideZ * width, core,
                center.x + rayX * len, center.y + rayY * len, center.z + rayZ * len, clear,
                center.x - sideX * width, center.y - sideY * width, center.z - sideZ * width, core);
        }
        double g = size * 0.55;
        int glow = Color.withAlpha(color, alpha * 0.45f);
        double[][] corners = {{rx * g, 0, rz * g}, {ux * g, uy * g, uz * g}, {-rx * g, 0, -rz * g}, {-ux * g, -uy * g, -uz * g}};
        for (int i = 0; i < 4; i++) {
            double[] p = corners[i], q = corners[(i + 1) & 3];
            mesh.triangle(center.x, center.y, center.z, glow, center.x + p[0], center.y + p[1], center.z + p[2], clear,
                center.x + q[0], center.y + q[1], center.z + q[2], clear);
        }
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.hud.isHidden()) return;
        long now = System.nanoTime();
        float delta = lastHudFrame == 0 ? 0 : Math.min((now - lastHudFrame) / 1.0e9f, 0.1f);
        lastHudFrame = now;
        Renderer2D r = event.renderer;
        if (showGrowing.isEnabled() && timers.isEnabled()) drawLabels(r);
        drawCard(r, delta);
    }

    private void drawLabels(Renderer2D r) {
        int limit = Math.min(maxLabels.getInt(), placed.length / 2);
        int drawn = 0;
        double labelRange = Math.min(LABEL_RANGE, range.get());
        int grow = Color.withAlpha(growColor.getColor(), 255);
        int ripe = Color.withAlpha(ripeColor.getColor(), 255);
        for (int i = 0, size = nearby.size(); i < size && drawn < limit; i++) {
            Spot spot = nearby.get(i);
            if (spot.distance > labelRange) break;
            if (spot.shown <= 0 || spot.kind != GROWING) continue;
            Vec3 top = new Vec3((spot.x0 + spot.x1) * 0.5, spot.y1 + 0.3, (spot.z0 + spot.z1) * 0.5);
            if (!Projector.toScreen(top, point) || point[2] < 0.3f) continue;
            float sx = point[0], sy = point[1];
            if (sx < -40 || sy < -20 || sx > r.width() + 40 || sy > r.height() + 20) continue;
            boolean crowded = false;
            for (int j = 0; j < drawn; j++) {
                if (Math.abs(placed[j * 2] - sx) < 52 && Math.abs(placed[j * 2 + 1] - sy) < 18) {
                    crowded = true;
                    break;
                }
            }
            if (crowded) continue;
            placed[drawn * 2] = sx;
            placed[drawn * 2 + 1] = sy;
            drawn++;

            double t = (spot.distance - labelRange * 0.6) / (labelRange * 0.4);
            float fade = t <= 0 ? 1 : t >= 1 ? 0 : (float) (1 - t * t * (3 - 2 * t));
            float alpha = fade * spot.shown;
            if (alpha <= 0.01f) continue;
            float scale = (float) Math.clamp(1.15 - spot.distance / 24, 0.75, 1.1);
            pill(r, spot, sx, sy, scale, alpha, grow, ripe);
        }
    }

    private void pill(Renderer2D r, Spot spot, float cx, float cy, float scale, float alpha, int grow, int ripe) {
        float progress = spot.progress();
        int color = Color.lerp(grow, ripe, progress * progress);
        String stage = spot.age + "/" + spot.maxAge;
        boolean stalled = !Double.isFinite(spot.seconds);
        String time = formatTime(spot.seconds);
        float stageSize = 8, timeSize = 7.5f;
        float stageWidth = Theme.MEDIUM.width(stage, stageSize);
        float timeWidth = Theme.REGULAR.width(time, timeSize);
        float ring = 5;
        float height = 17;
        float width = 4 + ring * 2 + 5 + stageWidth + 4 + timeWidth + 7;
        float left = cx - width / 2, top = cy - height / 2;

        r.push();
        r.translate(cx, cy);
        r.scale(scale, scale);
        r.translate(-cx, -cy);
        r.pushAlpha(alpha);
        r.shadow(left, top + 1, width, height, height / 2, 6, 0x66000000);
        r.rect(left, top, width, height, height / 2, CARD);
        r.outline(left, top, width, height, height / 2, 0.8f, Color.withAlpha(color, 0.28f));
        float ringX = left + 4 + ring, ringY = cy;
        r.arc(ringX, ringY, ring, 0, 360, 1.8f, Theme.TRACK);
        if (progress > 0) {
            r.shadow(ringX - ring, ringY - ring, ring * 2, ring * 2, ring, 4, Color.withAlpha(color, 0.35f));
            r.arc(ringX, ringY, ring, 0, 360 * progress, 1.8f, color);
        }
        r.circle(ringX, ringY, 1.3f, Color.withAlpha(color, 0.9f));
        float textX = ringX + ring + 5;
        HudStyle.text(r, Theme.MEDIUM, stage, textX, cy, stageSize, 0xFFFFFFFF);
        HudStyle.text(r, Theme.REGULAR, time, textX + stageWidth + 4, cy, timeSize, stalled ? Theme.ERROR : HudStyle.DIM);
        r.popAlpha();
        r.pop();
    }

    private void drawCard(Renderer2D r, float delta) {
        int total = ripeCount + growingCount + emptyCount;
        boolean inField = summary.isEnabled() && total >= 4 && nearest <= 6;
        float in = appear.update(inField ? 1 : 0, delta, inField ? 9 : 12);
        float ripeN = ripeShown.update(ripeCount, delta, 8);
        float growN = growingShown.update(growingCount, delta, 8);
        float emptyN = emptyShown.update(emptyCount, delta, 8);
        if (in <= 0.01f) return;

        int ripe = Color.withAlpha(ripeColor.getColor(), 255);
        int grow = Color.withAlpha(growColor.getColor(), 255);
        int empty = Color.withAlpha(emptyColor.getColor(), 255);
        String[] numbers = {String.valueOf(Math.round(ripeN)), String.valueOf(Math.round(growN)), String.valueOf(Math.round(emptyN))};
        String[] labels = {"Ripe", "Growing", "Empty"};
        int[] colors = {ripe, grow, empty};
        String eta = growingCount > 0 && slowest > 0 ? formatTime(slowest) : null;
        float numberSize = 9, labelSize = 8.5f, dot = 2.6f, gap = 12;
        float[] widths = new float[3];
        float content = 0;
        for (int i = 0; i < 3; i++) {
            widths[i] = dot * 2 + 5 + Theme.MEDIUM.width(numbers[i], numberSize) + 3 + Theme.REGULAR.width(labels[i], labelSize);
            if (i == 1 && eta != null) widths[i] += 4 + Theme.REGULAR.width(eta, labelSize);
            content += widths[i];
        }
        content += gap * 2;
        float padding = 10;
        float width = content + padding * 2;
        float height = 30;
        float cx = r.width() / 2;
        float eased = Animation.easeOutBack(in);
        float left = cx - width / 2;
        float top = 10 - (1 - Animation.easeOutCubic(in)) * 10;

        r.push();
        r.translate(cx, top);
        r.scale(0.85f + 0.15f * eased, 0.85f + 0.15f * eased);
        r.translate(-cx, -top);
        r.pushAlpha(Math.min(1, in * 1.4f));
        r.shadow(left, top + 2, width, height, HudStyle.RADIUS, 10, 0x80000000);
        r.rect(left, top, width, height, HudStyle.RADIUS, HudStyle.PANEL);
        r.outline(left, top, width, height, HudStyle.RADIUS, 0.8f, 0x14FFFFFF);

        float rowY = top + 12;
        float x = left + padding;
        float time = (System.currentTimeMillis() - start) / 1000f;
        for (int i = 0; i < 3; i++) {
            float pulse = 0.7f + 0.3f * (float) Math.sin(time * 3 + i * 1.3);
            r.shadow(x, rowY - dot * 2, dot * 2 + 0.01f, dot * 4, dot, 5, Color.withAlpha(colors[i], 0.45f * pulse));
            r.circle(x + dot, rowY, dot, colors[i]);
            float tx = x + dot * 2 + 5;
            HudStyle.text(r, Theme.MEDIUM, numbers[i], tx, rowY, numberSize, 0xFFFFFFFF);
            tx += Theme.MEDIUM.width(numbers[i], numberSize) + 3;
            HudStyle.text(r, Theme.REGULAR, labels[i], tx, rowY, labelSize, HudStyle.DIM);
            if (i == 1 && eta != null) {
                tx += Theme.REGULAR.width(labels[i], labelSize) + 4;
                HudStyle.text(r, Theme.REGULAR, eta, tx, rowY, labelSize, Color.withAlpha(grow, 0.85f));
            }
            x += widths[i];
            if (i < 2) {
                r.rect(x + gap / 2 - 0.4f, rowY - 4, 0.8f, 8, 0x1AFFFFFF);
                x += gap;
            }
        }

        float barX = left + padding, barY = top + height - 8, barW = width - padding * 2, barH = 2.5f;
        r.rect(barX, barY, barW, barH, barH / 2, Theme.TRACK);
        float sum = Math.max(1, ripeN + growN + emptyN);
        float[] shares = {ripeN / sum, growN / sum, emptyN / sum};
        float bx = barX;
        for (int i = 0; i < 3; i++) {
            float w = barW * shares[i];
            if (w < 0.5f) continue;
            r.rect(bx, barY, w, barH, barH / 2, colors[i]);
            bx += w;
        }
        r.popAlpha();
        r.pop();
    }
}
