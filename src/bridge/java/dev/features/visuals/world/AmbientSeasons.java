package dev.features.visuals.world;

import dev.gfx.world.JapanFx;
import dev.gfx.world.SakuraPetals;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.SplittableRandom;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class AmbientSeasons {
    public enum Season {
        CUSTOM, SPRING, SUMMER, AUTUMN, WINTER;

        static Season fromSetting(String setting) {
            return switch (setting) {
                case "Spring" -> SPRING;
                case "Summer" -> SUMMER;
                case "Autumn" -> AUTUMN;
                case "Winter" -> WINTER;
                default -> CUSTOM;
            };
        }
    }

    private static volatile Season palette = Season.CUSTOM;
    private static volatile boolean shaderMaterials;
    private static volatile boolean hurricane;

    private static final int[] BLOSSOMS = { 0xFFFDB3D6, 0xFFFFE5EF, 0xFFEB80B5, 0xFFFFDF89 };
    private static final Block[] SPRING_FLOWERS = { Blocks.OXEYE_DAISY, Blocks.PINK_TULIP, Blocks.ALLIUM, Blocks.AZURE_BLUET };
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);
    private static final Map<BlockState, List<BlockTintSource>> TINTS = new ConcurrentHashMap<>();
    private static final int MAX_DROPS = 900;
    private static final int MAX_RAIN_HITS = 240;
    private static final int MAX_FLOWERS = 700;
    private static final double RAIN_RADIUS = 26;
    private static final double UPWIND = 2.2;
    private static final double CLIP_RANGE = 10;
    private static final double SPLASH_RANGE = 28;
    private static final double FLOWER_RANGE = 48;

    private static final class Drop {
        double x, y, z;
        double velocityX, velocityY, velocityZ;
        final float size, phase;
        final double born;

        Drop(double x, double y, double z, double velocityY, float size, float phase, double born) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.velocityX = 0.75;
            this.velocityY = velocityY;
            this.velocityZ = -0.32;
            this.size = size;
            this.phase = phase;
            this.born = born;
        }
    }
    private record RainHit(Vec3 position, float size, float phase, double born, boolean water) {}
    private record Flower(float x, float z, float height, int color, double born) {}

    private final SakuraPetals foliage = new SakuraPetals(2250);
    private final List<Drop> drops = new ArrayList<>();
    private final List<RainHit> rainHits = new ArrayList<>();
    private final Map<BlockPos, Flower> flowers = new LinkedHashMap<>();
    private ClientLevel lastLevel;
    private final LongOpenHashSet columns = new LongOpenHashSet();
    private final LongOpenHashSet weatherColumns = new LongOpenHashSet();
    private final LongOpenHashSet flowerChunks = new LongOpenHashSet();
    private int flowerTick;
    private double time;
    private double emission;
    private double rainEmission;

    public static Season palette() {
        return palette;
    }

    public static BlockState renderPlant(BlockState state, BlockPos pos) {
        Season season = palette;
        if (season == Season.SPRING && (state.is(Blocks.OAK_LEAVES) || state.is(Blocks.BIRCH_LEAVES))
            && state.getFluidState().isEmpty()) {
            // Select groves in world space so adjacent foliage keeps a coherent palette.
            int grove = Long.hashCode(net.minecraft.util.Mth.getSeed(pos.getX() >> 3, 0, pos.getZ() >> 3));
            if ((grove & 3) < 2) return Blocks.CHERRY_LEAVES.defaultBlockState();
        }
        if (!state.is(Blocks.SHORT_GRASS) || (season != Season.SPRING && season != Season.SUMMER)) return state;

        int patch = Long.hashCode(net.minecraft.util.Mth.getSeed(pos.getX() >> 2, 0, pos.getZ() >> 2));
        int plant = Long.hashCode(net.minecraft.util.Mth.getSeed(pos.getX(), pos.getY(), pos.getZ()));
        if (season == Season.SPRING && (patch & 3) != 0 && (plant & 7) < 3) {
            return SPRING_FLOWERS[(patch >>> 4) & 3].defaultBlockState();
        }
        if (season == Season.SUMMER && (patch & 3) == 0 && (plant & 7) < 3) {
            return Blocks.FERN.defaultBlockState();
        }
        return state;
    }

    public static List<BlockTintSource> tintSources(BlockState state, List<BlockTintSource> sources) {
        Season current = palette;
        if (shaderMaterials || current == Season.CUSTOM || sources.isEmpty()) return sources;
        boolean leaves = state.is(BlockTags.LEAVES);
        if (!leaves && !state.is(Blocks.GRASS_BLOCK) && !state.is(Blocks.SHORT_GRASS)
            && !state.is(Blocks.TALL_GRASS) && !state.is(Blocks.FERN) && !state.is(Blocks.LARGE_FERN)) return sources;
        return TINTS.computeIfAbsent(state, ignored -> {
            int target = switch (current) {
                case SPRING -> leaves ? 0xFFF0AAAF : 0xFFA7CB61;
                case SUMMER -> leaves ? 0xFF69BB40 : 0xFF86D34D;
                case AUTUMN -> leaves ? 0xFFD3742E : 0xFFADA059;
                case WINTER -> leaves ? 0xFFB0C8CF : 0xFFD4E5EA;
                case CUSTOM -> -1;
            };
            float strength = switch (current) {
                case SPRING -> leaves ? 0.86f : 0.58f;
                case SUMMER -> 0.7f;
                case AUTUMN -> leaves ? 0.87f : 0.72f;
                case WINTER -> 0.88f;
                case CUSTOM -> 0;
            };
            return sources.stream().map(source -> (BlockTintSource) new BlockTintSource() {
                @Override
                public int color(BlockState block) {
                    return source.color(block);
                }

                @Override
                public int colorInWorld(BlockState block, BlockAndTintGetter level, BlockPos position) {
                    return Color.lerp(source.colorInWorld(block, level, position) | 0xFF000000, target, strength);
                }

                @Override
                public int colorAsTerrainParticle(BlockState block, BlockAndTintGetter level, BlockPos position) {
                    return Color.lerp(source.colorAsTerrainParticle(block, level, position) | 0xFF000000, target, strength);
                }
            }).toList();
        });
    }

    static void setPalette(Season next, boolean refreshChunks) {
        Season previous = palette;
        if (next == previous) return;
        palette = next;
        TINTS.clear();
        Minecraft mc = Minecraft.getInstance();
        boolean changeModels = previous == Season.SPRING || previous == Season.SUMMER || next == Season.SPRING || next == Season.SUMMER;
        if (refreshChunks && (!shaderMaterials || changeModels) && mc.level != null) mc.levelExtractor.allChanged();
    }

    static void setShaderMaterials(boolean active, boolean refreshChunks) {
        if (shaderMaterials == active) return;
        shaderMaterials = active;
        var mc = Minecraft.getInstance();
        if (refreshChunks && mc.level != null) mc.levelExtractor.allChanged();
    }

    void clear() {
        foliage.clear();
        drops.clear();
        rainHits.clear();
        flowers.clear();
        flowerChunks.clear();
        flowerTick = 0;
        lastLevel = null;
        time = 0;
        emission = rainEmission = 0;
    }

    void tick(ClientLevel level) {
        if (level != lastLevel) {
            clear();
            lastLevel = level;
        }
        if (palette != Season.SPRING) {
            if (!flowers.isEmpty()) {
                flowers.clear();
                flowerChunks.clear();
            }
            return;
        }
        if (++flowerTick % 5 != 0) return;
        World3D.loadedColumns(level, columns);
        if (flowerTick % 40 == 0) {
            flowerChunks.removeIf(key -> !level.hasChunk(ChunkPos.getX(key), ChunkPos.getZ(key)));
            flowers.keySet().removeIf(pos -> !level.hasChunkAt(pos) || !level.getBlockState(pos).isAir());
        }
        var iterator = columns.iterator();
        int budget = 36;
        while (iterator.hasNext() && budget > 0) {
            long key = iterator.nextLong();
            if (!flowerChunks.add(key)) continue;
            budget--;
            SplittableRandom random = new SplittableRandom(key ^ 0x53D159A374B9CDE4L);
            int count = 2 + random.nextInt(4);
            for (int i = 0; i < count; i++) {
                BlockPos top = sampleTop(level, key, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, random.nextInt(16), random.nextInt(16));
                if (flowers.size() >= MAX_FLOWERS) return;
                if (top == null || !level.canSeeSky(top) || !level.getBlockState(top).isAir()
                    || !level.getBlockState(top.below()).is(Blocks.GRASS_BLOCK)) continue;
                flowers.putIfAbsent(top, new Flower(random.nextFloat(0.19f, 0.81f), random.nextFloat(0.19f, 0.81f),
                    random.nextFloat(0.22f, 0.50f), BLOSSOMS[random.nextInt(BLOSSOMS.length)], time));
            }
        }
    }
    static void setHurricane(boolean enabled) {
        hurricane = enabled;
    }

    public static boolean hasCustomWeather() {
        return hurricane || palette != Season.CUSTOM;
    }

    void render(ClientLevel level, World3D world, double density, float delta, float rain, float wind) {
        time += delta;
        double rate = switch (palette) {
            case SPRING -> 118;
            case SUMMER -> 25;
            case AUTUMN -> 175;
            default -> 0;
        };
        emission += delta * rate * (1 - rain) * density;
        rainEmission += delta * (200 + 160 * wind) * rain * density;
        Vec3 camera = world.camera();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (emission >= 1) {
            World3D.loadedColumns(level, weatherColumns);
            long[] loaded = weatherColumns.toLongArray();
            while (loaded.length != 0 && emission >= 1) {
                emission -= 1;
                spawnFoliage(level, loaded[random.nextInt(loaded.length)], random, wind);
            }
        }
        while (rainEmission >= 1) {
            rainEmission -= 1;
            spawnRain(level, camera, random, wind);
        }

        World3D.Mesh mesh = world.mesh(World3D.Layer.SURFACE);
        if (!drops.isEmpty() || !rainHits.isEmpty()) {
            World3D.Mesh particles = world.mesh(World3D.Layer.TRANSLUCENT);
            drawPrecipitation(level, particles, camera, rain, wind, delta);
            particles.submit();
        }
        if (!hurricane && palette != Season.WINTER) {
            int tint = palette == Season.AUTUMN ? 0xFFE58E39 : palette == Season.SPRING ? 0xFFFFC4DD : 0xFFF9E8A1;
            SakuraPetals.Shape shape = switch (palette) {
                case AUTUMN -> SakuraPetals.Shape.MAPLE;
                case SUMMER -> SakuraPetals.Shape.POLLEN;
                default -> SakuraPetals.Shape.PETAL;
            };
            foliage.render(world, tint, palette == Season.SPRING ? 0.39f : palette == Season.AUTUMN ? 0.81f : 0.96f, level, delta, shape);
            if (palette == Season.SPRING) drawFlowers(mesh, level, camera);
        }
        mesh.submit();
    }

    private void spawnFoliage(ClientLevel level, long chunk, ThreadLocalRandom random, float weatherWind) {
        BlockPos top = sampleTop(level, chunk, Heightmap.Types.MOTION_BLOCKING, random.nextInt(16), random.nextInt(16));
        if (top == null || !level.canSeeSky(top)) return;
        double x = top.getX() + random.nextDouble();
        double z = top.getZ() + random.nextDouble();
        boolean canopy = level.getBlockState(top.below()).is(BlockTags.LEAVES);
        double height = canopy && random.nextBoolean() ? random.nextDouble(0.4, 3.2)
            : palette == Season.SUMMER ? random.nextDouble(0.6, 4.0) : random.nextDouble(5.5, 19.5);
        double direction = random.nextDouble(Math.PI * 2);
        double breeze = random.nextDouble(0.18, 1.35) * (1.0 + weatherWind * 0.85);
        foliage.fall(new Vec3(x, top.getY() + height, z), top.getY(),
            new Vec3(Math.cos(direction) * breeze, 0, Math.sin(direction) * breeze));
    }

    private void spawnRain(ClientLevel level, Vec3 camera, ThreadLocalRandom random, float gust) {
        if (drops.size() >= MAX_DROPS) return;
        double angle = random.nextDouble(Math.PI * 2);
        double reach = RAIN_RADIUS * Math.pow(random.nextDouble(), 0.75);
        double x = camera.x + Math.cos(angle) * reach - UPWIND * (1 + gust * 3);
        double z = camera.z + Math.sin(angle) * reach + UPWIND * 0.45 * (1 + gust * 3);
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        if (!level.hasChunk(blockX >> 4, blockZ >> 4)) return;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ);
        double y = Math.max(top, camera.y - 6) + random.nextDouble(4.0, 15.0);
        drops.add(new Drop(x, y, z, -random.nextFloat(13f, 21f), random.nextFloat(0.026f, 0.075f), random.nextFloat(0, 6.28318f), time));
    }

    private static BlockPos sampleTop(ClientLevel level, long key, Heightmap.Types heightmap, int localX, int localZ) {
        int chunkX = ChunkPos.getX(key), chunkZ = ChunkPos.getZ(key);
        if (!level.hasChunk(chunkX, chunkZ)) return null;
        int x = (chunkX << 4) + localX, z = (chunkZ << 4) + localZ;
        return new BlockPos(x, level.getHeight(heightmap, x, z), z);
    }
    private void drawPrecipitation(ClientLevel level, World3D.Mesh particles, Vec3 camera, float rain, float gust, float delta) {
        var mc = Minecraft.getInstance();
        var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
        var player = mc.player;
        double easing = 1 - Math.exp(-3.3 * delta);
        for (int i = drops.size() - 1; i >= 0; i--) {
            Drop drop = drops.get(i);
            double age = time - drop.born;
            double current = time * 0.70 + drop.phase + drop.z * 0.018;
            double windX = 0.8 + gust * (5.0 + Math.sin(current) * 2.6);
            double windZ = -0.37 + gust * (-1.5 + Math.cos(current * 1.13) * 3.1);
            drop.velocityX += (windX - drop.velocityX) * easing;
            drop.velocityZ += (windZ - drop.velocityZ) * easing;
            double nextX = drop.x + drop.velocityX * delta;
            double nextY = drop.y + drop.velocityY * delta;
            double nextZ = drop.z + drop.velocityZ * delta;
            int blockX = (int) Math.floor(nextX), blockZ = (int) Math.floor(nextZ);
            if (!level.hasChunk(blockX >> 4, blockZ >> 4) || age > 3.1 || nextY < level.getMinY()) {
                removeDrop(i);
                continue;
            }
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ);
            if (delta > 0 && nextY <= top + 1.6) {
                double away = Math.abs(nextX - camera.x) + Math.abs(nextZ - camera.z);
                if (away < CLIP_RANGE && player != null) {
                    if (landNear(level, player, drop, nextX, nextY, nextZ)) {
                        removeDrop(i);
                        continue;
                    }
                } else if (nextY <= top) {
                    if (away < SPLASH_RANGE) splash(level, nextX, top, nextZ, drop, blockX, blockZ);
                    removeDrop(i);
                    continue;
                }
            }
            drop.x = nextX;
            drop.y = nextY;
            drop.z = nextZ;
            if (frustum != null && !frustum.pointInFrustum(nextX, nextY, nextZ)) continue;
            double dx = nextX - camera.x, dy = nextY - camera.y, dz = nextZ - camera.z;
            float alpha = (float) Math.clamp(Math.min(age * 4, Math.sqrt(dx * dx + dy * dy + dz * dz) - 0.22), 0, 1);
            Vec3 at = new Vec3(nextX, nextY, nextZ);
            Vec3 tail = new Vec3(nextX - drop.velocityX * 0.055, nextY - drop.velocityY * 0.055, nextZ - drop.velocityZ * 0.055);
            JapanFx.streak(particles, camera, at, tail, drop.size * 0.47, Color.withAlpha(0xFFB5C8DC, alpha * 0.61f * rain), 0);
        }
        for (int i = rainHits.size() - 1; i >= 0; i--) {
            RainHit hit = rainHits.get(i);
            double phase = (time - hit.born) / (hit.water ? 0.55 : 0.24);
            if (phase >= 1) {
                rainHits.remove(i);
                continue;
            }
            Vec3 at = hit.position;
            if (frustum != null && !frustum.pointInFrustum(at.x, at.y + 0.1, at.z)) continue;
            float alpha = rain * (float) ((1 - phase) * Math.min(1, phase * 12));
            if (hit.water) {
                JapanFx.ring(particles, at, hit.size * (0.65 + phase * 4.5), hit.size * 0.24 * (1 - phase),
                    Color.withAlpha(0xFFCEF1FF, alpha * 0.49f), 12);
            } else {
                drawRainContact(particles, camera, hit, phase, alpha);
            }
        }
    }

    private boolean landNear(ClientLevel level, Entity player, Drop drop, double nextX, double nextY, double nextZ) {
        var hit = level.clip(new ClipContext(new Vec3(drop.x, drop.y, drop.z), new Vec3(nextX, nextY, nextZ), ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, player));
        if (hit.getType() == HitResult.Type.MISS) return false;
        if (hit.getDirection() == Direction.UP && rainHits.size() < MAX_RAIN_HITS) {
            boolean water = level.getFluidState(hit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER);
            rainHits.add(new RainHit(hit.getLocation().add(0, 0.018, 0), drop.size, drop.phase, time, water));
        }
        return true;
    }

    private void splash(ClientLevel level, double x, int top, double z, Drop drop, int blockX, int blockZ) {
        if (rainHits.size() >= MAX_RAIN_HITS) return;
        boolean water = level.getFluidState(new BlockPos(blockX, top - 1, blockZ)).is(net.minecraft.tags.FluidTags.WATER);
        rainHits.add(new RainHit(new Vec3(x, top + 0.018, z), drop.size, drop.phase, time, water));
    }

    private void removeDrop(int index) {
        int last = drops.size() - 1;
        drops.set(index, drops.get(last));
        drops.remove(last);
    }

    private static void drawRainContact(World3D.Mesh mesh, Vec3 camera, RainHit hit, double phase, float alpha) {
        double distance = hit.size * phase * 2.4;
        double lift = hit.size * 4 * phase * (1 - phase);
        for (int i = 0; i < 3; i++) {
            double direction = hit.phase + i * (Math.PI * 2 / 3);
            Vec3 tip = hit.position.add(Math.cos(direction) * distance, lift, Math.sin(direction) * distance);
            JapanFx.streak(mesh, camera, tip, tip.lerp(hit.position, 0.28), hit.size * 0.13,
                Color.withAlpha(0xFFBBDCF0, alpha * 0.58f), 0);
        }
    }

    private void drawFlowers(World3D.Mesh mesh, ClientLevel level, Vec3 camera) {
        var frustum = Minecraft.getInstance().gameRenderer.mainCamera().getCullFrustum();
        for (var entry : flowers.entrySet()) {
            Flower flower = entry.getValue();
            BlockPos pos = entry.getKey();
            double awayX = pos.getX() + 0.5 - camera.x, awayZ = pos.getZ() + 0.5 - camera.z;
            if (awayX * awayX + awayZ * awayZ > FLOWER_RANGE * FLOWER_RANGE) continue;
            if (frustum != null && !frustum.pointInFrustum(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5)) continue;
            if (!level.getBlockState(pos).isAir()) continue;
            double growth = Math.clamp((time - flower.born) * 0.5, 0, 1);
            if (growth < 0.05) continue;
            double bend = Math.sin(time * 2.2 + pos.getX() * 0.41 + pos.getZ() * 0.36) * 0.07 * growth;
            Vec3 base = new Vec3(pos.getX() + flower.x, pos.getY(), pos.getZ() + flower.z);
            Vec3 tip = base.add(bend, flower.height * growth, bend * 0.5);
            Vec3 offset = new Vec3(0.014, 0, 0);
            mesh.quad(base.subtract(offset), 0xFF467836, base.add(offset), 0xFF467836,
                tip.add(offset), 0xFF8ACB59, tip.subtract(offset), 0xFF8ACB59);
            Vec3 side = new Vec3(0, 0, 0.014);
            mesh.quad(base.subtract(side), 0xFF467836, base.add(side), 0xFF467836,
                tip.add(side), 0xFF8ACB59, tip.subtract(side), 0xFF8ACB59);
            for (int i = 0; i < 5; i++) {
                double angle = i * Math.PI * 2 / 5;
                Vec3 petal = tip.add(Math.cos(angle) * 0.065 * growth, 0.014, Math.sin(angle) * 0.065 * growth);
                JapanFx.disc(mesh, petal, EAST, SOUTH, 0.05 * growth, flower.color, flower.color, 5);
            }
            JapanFx.disc(mesh, tip.add(0, 0.026, 0), EAST, SOUTH, 0.04 * growth, 0xFFFFDC6B, 0xFFFFB649, 7);
        }
    }
}
