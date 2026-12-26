package dev.features.visuals.world;

import dev.core.event.render.WorldRenderEvent;
import net.minecraft.world.level.ChunkPos;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.SplittableRandom;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class Lanterns {
    private static final int SIDES = 40;
    private static final int MID_SIDES = 16;
    private static final double NEAR_LOD = 30;
    private static final double FAR_LOD = 72;
    private static final Quaternionf ROTATION = new Quaternionf();
    private static final Vector3f SCRATCH = new Vector3f();
    private static final double PHYSICS_RANGE = 96;
    private static final double GONE = -10;
    private static final double STRETCH = 0.70;
    private static final double[] RINGS = { -0.53, -0.46, -0.36, -0.24, -0.11, 0.03, 0.18, 0.33, 0.46, 0.55, 0.59 };
    private static final double[] WIDTHS = { 0.211, 0.232, 0.256, 0.282, 0.305, 0.322, 0.329, 0.323, 0.304, 0.264, 0.202 };
    private static final Vec3[][] NEAR_PAPER = new Vec3[RINGS.length][SIDES];
    private static final int[][] NEAR_COLORS = new int[RINGS.length][SIDES];
    private static final Vec3[][] MID_PAPER = new Vec3[RINGS.length][MID_SIDES];
    private static final int[][] MID_COLORS = new int[RINGS.length][MID_SIDES];
    private static final int PAPER = 0xFFFFD34F;
    private static final int FLAME = 0xFFFFEB98;
    private static final int MAX_SPARKS = 960;
    private static final double GARDEN_PEDESTAL = 0.30;


    private static final class Lantern {
        Vec3 position;
        Vec3 velocity = Vec3.ZERO;
        Vec3 draft = Vec3.ZERO;
        double buoyancy;
        double phase;
        double scale;
        double yaw;
        double roll, pitch;
        double rollSpeed, pitchSpeed;
        double heat, fuel, age;
        float emberTime;
    }

    private static final class Ember {
        Vec3 position;
        Vec3 velocity;
        float phase;
        float drag;
        float age;
        float life;
    }

    private final Long2ObjectOpenHashMap<Lantern> lanterns = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet columns = new LongOpenHashSet();
    private final LongOpenHashSet gardenColumns = new LongOpenHashSet();
    private final Long2ObjectOpenHashMap<GardenLantern> garden = new Long2ObjectOpenHashMap<>();
    private record GardenLantern(Vec3 base, double yaw, double phase) {}
    private final List<Ember> embers = new ArrayList<>();
    private int lastPlacementTick = Integer.MIN_VALUE;
    private double time;

    void clear() {
        lanterns.clear();
        garden.clear();
        columns.clear();
        gardenColumns.clear();
        embers.clear();
        lastPlacementTick = Integer.MIN_VALUE;
        time = 0;
    }

    void render(Minecraft mc, WorldRenderEvent event, String style, double frequency, double size, float delta) {
        time += delta;
        var level = mc.level;
        boolean paperEnabled = style.equals("Paper") || style.equals("All");
        boolean gardenEnabled = style.equals("Garden Lanterns") || style.equals("All");
        int tick = mc.player.tickCount;
        boolean refresh = tick != lastPlacementTick;
        if (refresh) {
            lastPlacementTick = tick;
            World3D.loadedColumns(level, columns);
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (refresh && paperEnabled) {
            var iterator = columns.iterator();
            double chance = frequency / 245.0;
            while (iterator.hasNext()) {
                long key = iterator.nextLong();
                if (lanterns.containsKey(key)) continue;
                int chunkX = ChunkPos.getX(key), chunkZ = ChunkPos.getZ(key);
                if (!level.hasChunk(chunkX, chunkZ)) continue;
                SplittableRandom seed = new SplittableRandom(key ^ 0x9C49DA6AE9FDB309L);
                if (seed.nextDouble() >= chance) continue;
                double x = (chunkX << 4) + seed.nextDouble(2, 14);
                double z = (chunkZ << 4) + seed.nextDouble(2, 14);
                int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
                if (height <= level.getMinY()) continue;
                Lantern lantern = new Lantern();
                lantern.scale = seed.nextDouble(0.64, 1.02);
                double scale = lantern.scale * size;
                double ageOffset = (level.getGameTime() * 0.05 + seed.nextDouble(50)) % 31;
                lantern.position = new Vec3(x, height + 1.6 * scale + 3.0 + ageOffset * 0.62, z);
                if (!level.noCollision(bounds(lantern.position, scale))) continue;
                lantern.buoyancy = seed.nextDouble(1.22, 2.02);
                lantern.phase = seed.nextDouble() * 100;
                lantern.yaw = seed.nextDouble(Math.PI * 2);
                lantern.fuel = random.nextDouble(28, 58);
                lantern.heat = 0.85;
                lantern.age = 0;
                lantern.emberTime = random.nextFloat() * 0.2f;
                lanterns.put(key, lantern);
            }
        }
        if (refresh) {
            lanterns.long2ObjectEntrySet().removeIf(entry -> entry.getValue().fuel < -3.5
                || !level.hasChunk(ChunkPos.getX(entry.getLongKey()), ChunkPos.getZ(entry.getLongKey())));
            if (gardenEnabled) updateGroundLanterns(mc, frequency);
        }
        var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
        World3D.Mesh body = event.world.mesh(World3D.Layer.SURFACE);
        World3D.Mesh light = event.world.mesh(World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        if (paperEnabled) for (Lantern lantern : lanterns.values()) {
            double scale = lantern.scale * size;
            if (!level.hasChunkAt(BlockPos.containing(lantern.position))) {
                lantern.fuel = GONE;
                continue;
            }
            if (delta > 0) {
                if (lantern.position.distanceToSqr(camera) > PHYSICS_RANGE * PHYSICS_RANGE) {
                    lantern.age += delta;
                    lantern.fuel -= delta;
                } else {
                    int steps = (int) Math.ceil(delta / 0.025);
                    for (int i = 0; i < steps; i++) advance(mc, lantern, scale, delta / steps);
                }
            }
            float fade = (float) Math.clamp(Math.min(lantern.age / 1.2, (lantern.fuel + 3) / 3), 0, 1);
            if (fade <= 0.01f) continue;
            double t = time + lantern.phase;
            float flicker = (float) ((0.82 + 0.10 * Math.sin(t * 8.7) + 0.055 * Math.sin(t * 19.3)
                + 0.025 * Math.sin(t * 31.1)) * Math.clamp(lantern.fuel / 3, 0, 1));
            AABB bounds = bounds(lantern.position, scale);
            boolean visible = frustum == null || frustum.isVisible(bounds.inflate(0.5));
            if (visible) drawLantern(body, light, camera, lantern, scale, fade, flicker, t);
            lantern.emberTime -= delta;
            boolean emit = delta > 0 && lantern.emberTime <= 0 && flicker > 0.15f;
            float lightRadius = (float) Math.min(2.75, 2.0 * scale);
            boolean lit = flicker > 0.012f && (visible || frustum.isVisible(bounds.inflate(lightRadius)));
            if (emit || lit) {
                Quaternionf rotation = new Quaternionf().rotationYXZ((float) lantern.yaw, (float) lantern.pitch, (float) lantern.roll);
                Vec3 flame = point(lantern.position, rotation, new Vector3f(), scale, 0, -0.497, 0);
                if (lit) DynamicLights.addLantern(flame, PAPER, lightRadius, 0.64f * fade * flicker);
                if (emit) {
                    lantern.emberTime = random.nextFloat(0.08f, 0.19f);
                    int burst = random.nextInt(2, 5);
                    for (int i = 0; i < burst && embers.size() < MAX_SPARKS; i++) {
                        spawnEmber(flame, lantern.velocity.add(lantern.draft.scale(0.45)), random);
                    }
                }
            }
        }
        if (gardenEnabled) for (GardenLantern lamp : garden.values()) {
            double radius = size * 0.33;
            Vec3 base = lamp.base;
            AABB bounds = new AABB(base.x - radius, base.y, base.z - radius,
                base.x + radius, base.y + size * (0.75 + GARDEN_PEDESTAL), base.z + radius);
            boolean visible = frustum == null || frustum.isVisible(bounds);
            if (visible || frustum.isVisible(bounds.inflate(1.9))) {
                drawGardenLantern(body, light, lamp, size, visible);
            }
        }
        drawEmbers(mc, light, camera, delta);
        body.submit();
        light.submit();
    }

    private void updateGroundLanterns(Minecraft mc, double frequency) {
        var level = mc.level;
        gardenColumns.removeIf(key -> !level.hasChunk(ChunkPos.getX(key), ChunkPos.getZ(key)));
        garden.keySet().retainAll(gardenColumns);
        garden.values().removeIf(lamp -> !hasSupport(level, BlockPos.containing(lamp.base)));
        var iterator = columns.iterator();
        while (iterator.hasNext()) {
            long key = iterator.nextLong();
            if (!gardenColumns.add(key)) continue;
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            if (!level.hasChunk(cx, cz)) continue;
            SplittableRandom seed = new SplittableRandom(key ^ 0x432190DF2C4F975CL);
            if (seed.nextDouble() >= 0.055 + frequency / 450.0) continue;
            for (int attempt = 0; attempt < 5; attempt++) {
                int x = (cx << 4) + seed.nextInt(2, 14), z = (cz << 4) + seed.nextInt(2, 14);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                BlockPos pos = new BlockPos(x, y, z);
                if (!level.canSeeSky(pos) || !hasSupport(level, pos)) continue;
                Vec3 base = Vec3.atBottomCenterOf(pos);
                garden.put(key, new GardenLantern(base, seed.nextDouble(Math.PI * 2), seed.nextDouble(100)));
                break;
            }
        }
    }

    private static boolean hasSupport(net.minecraft.client.multiplayer.ClientLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).isAir()) return false;
        BlockPos support = pos.below();
        var ground = level.getBlockState(support);
        return ground.getFluidState().isEmpty() && !ground.is(net.minecraft.tags.BlockTags.LEAVES)
            && ground.isFaceSturdy(level, support, Direction.UP);
    }

    private static float candleFlicker(double t) {
        return (float) (0.77 + 0.14 * Math.sin(t * 10.7) + 0.08 * Math.sin(t * 17.9));
    }

    private void drawGardenLantern(World3D.Mesh body, World3D.Mesh glow, GardenLantern lamp, double size, boolean visible) {
        Vec3 right = new Vec3(Math.cos(lamp.yaw), 0, Math.sin(lamp.yaw)).scale(size);
        Vec3 forward = new Vec3(-right.z, 0, right.x);
        Vec3 up = JapanFx.UP.scale(size);
        Vec3 base = lamp.base.add(up.scale(GARDEN_PEDESTAL));
        Vec3 wick = base.add(up.scale(0.23));
        double t = time + lamp.phase;
        float flame = candleFlicker(t);
        DynamicLights.addLantern(wick, 0xFFFFD797, (float) Math.min(1.9, 1.45 * size), 0.42f * flame);
        if (!visible) return;

        int bronze = 0xFF65533C;
        JapanFx.box(body, lamp.base.add(up.scale(GARDEN_PEDESTAL * 0.5)), right.scale(0.17),
            up.scale(GARDEN_PEDESTAL * 0.5), forward.scale(0.17), 0xFF7B7165);
        JapanFx.box(body, base.add(up.scale(0.045)), right.scale(0.23), up.scale(0.045), forward.scale(0.23), 0xFF847D70);
        JapanFx.box(body, base.add(up.scale(0.087)), right.scale(0.20), up.scale(0.013), forward.scale(0.20), 0xFFAC9C86);
        JapanFx.box(body, base.add(up.scale(0.12)), right.scale(0.173), up.scale(0.032), forward.scale(0.173), bronze);
        JapanFx.box(body, base.add(up.scale(0.455)), right.scale(0.196), up.scale(0.024), forward.scale(0.196), bronze);
        Vec3[] corners = {
            right.add(forward).scale(0.147), forward.subtract(right).scale(0.147),
            right.add(forward).scale(-0.147), right.subtract(forward).scale(0.147)
        };
        Vec3 roof = base.add(up.scale(0.60));
        JapanFx.box(body, roof.add(up.scale(0.028)), right.scale(0.027), up.scale(0.029), forward.scale(0.027), 0xFFAC8657);
        for (int i = 0; i < corners.length; i++) {
            Vec3 offset = corners[i];
            Vec3 next = corners[(i + 1) & 3];
            JapanFx.box(body, base.add(offset).add(up.scale(0.286)), right.scale(0.014),
                up.scale(0.152), forward.scale(0.014), bronze);
            Vec3 lower = base.add(offset).add(up.scale(0.151));
            Vec3 lowerNext = base.add(next).add(up.scale(0.151));
            Vec3 panel = up.scale(0.284);
            int amber = Color.withAlpha(0xFFFFBE72, 0.17f * flame);
            int pale = Color.withAlpha(0xFFFFE9AF, 0.075f * flame);
            glow.quad(lower, amber, lowerNext, amber, lowerNext.add(panel), pale, lower.add(panel), pale);
            Vec3 lip = base.add(up.scale(0.475));
            int rim = ColorFx.shade(bronze, 0.79f + i * 0.08f);
            body.triangle(roof, 0xFF8F7653, lip.add(offset.scale(1.3)), rim, lip.add(next.scale(1.3)), rim);
        }
        JapanFx.box(body, wick.add(up.scale(-0.034)), right.scale(0.027), up.scale(0.035), forward.scale(0.027), 0xFFE4CC9E);
        flameTongue(glow, wick, right, forward, Vec3.ZERO, size, 0.030, 0.112, t, 1.8, flame, 0xFFFFBB5E);
    }

    private void advance(Minecraft mc, Lantern lantern, double scale, double dt) {
        Vec3 position = lantern.position;
        double wet = Math.max(mc.level.getRainLevel(1), SeasonGrade.rainAmount());
        double wind = 1 + wet + SeasonGrade.windAmount() * 2.2;
        Vec3 breeze = new Vec3(0.43 + 0.32 * Math.sin(time * 0.69 + position.z * 0.061),
            0.09 * Math.sin(time * 1.14 + lantern.phase), 0.25 + 0.31 * Math.cos(time * 0.81 + position.x * 0.052)).scale(wind);
        lantern.age += dt;
        lantern.fuel -= dt * (1 + wet * 1.4);
        double targetHeat = Math.clamp(lantern.fuel / 5, 0, 1) * (1 - wet * 0.22);
        lantern.heat += (targetHeat - lantern.heat) * (1 - Math.exp(-dt * 0.9));
        Vec3 relative = breeze.subtract(lantern.velocity);
        lantern.draft = relative;
        double lift = lantern.buoyancy * lantern.heat - 0.64;
        Vec3 velocity = lantern.velocity.add(relative.scale(dt * 0.85)).add(0, dt * lift, 0);
        Vec3 motion = velocity.scale(dt);
        AABB box = bounds(position, scale);
        var shapes = mc.level.getBlockCollisions(null, box.expandTowards(motion).inflate(0.002));
        double dy = Shapes.collide(Direction.Axis.Y, box, shapes, motion.y);
        double dx = Shapes.collide(Direction.Axis.X, box.move(0, dy, 0), shapes, motion.x);
        double dz = Shapes.collide(Direction.Axis.Z, box.move(dx, dy, 0), shapes, motion.z);
        boolean hitX = dx != motion.x, hitY = dy != motion.y, hitZ = dz != motion.z;
        lantern.position = position.add(dx, dy, dz);
        lantern.velocity = new Vec3(hitX ? velocity.x * -0.28 : velocity.x, hitY ? velocity.y * -0.20 : velocity.y,
            hitZ ? velocity.z * -0.28 : velocity.z);
        var lowerEdge = BlockPos.containing(lantern.position.add(0, -scale * 0.53 * STRETCH, 0));
        if (!mc.level.getFluidState(lowerEdge).isEmpty()) lantern.fuel = Math.min(lantern.fuel, 0);
        lantern.pitchSpeed += (relative.z * 1.8 - lantern.pitch * 11 - lantern.pitchSpeed * 3.7) * dt;
        lantern.rollSpeed += (-relative.x * 1.8 - lantern.roll * 11 - lantern.rollSpeed * 3.7) * dt;
        if (hitZ) lantern.pitchSpeed -= velocity.z * 0.85;
        if (hitX) lantern.rollSpeed += velocity.x * 0.85;
        lantern.pitch = Math.clamp(lantern.pitch + lantern.pitchSpeed * dt, -0.32, 0.32);
        lantern.roll = Math.clamp(lantern.roll + lantern.rollSpeed * dt, -0.32, 0.32);
        lantern.yaw += (0.04 + 0.16 * Math.sin(time * 0.58 + lantern.phase)) * dt;
    }

    private static AABB bounds(Vec3 center, double scale) {
        double width = scale * 0.40;
        return new AABB(center.x - width, center.y - scale * 0.53 * STRETCH, center.z - width,
            center.x + width, center.y + scale * 0.61 * STRETCH, center.z + width);
    }

    private static void drawLantern(World3D.Mesh body, World3D.Mesh light, Vec3 camera, Lantern lantern, double scale,
                                    float fade, float flicker, double t) {
        Vec3 center = lantern.position;
        double distance = center.distanceToSqr(camera);
        if (distance > FAR_LOD * FAR_LOD) {
            drawFarLantern(light, camera, center, scale, fade, flicker);
            return;
        }
        boolean near = distance <= NEAR_LOD * NEAR_LOD;
        int sides = near ? SIDES : MID_SIDES;
        Quaternionf rotation = ROTATION.rotationYXZ((float) lantern.yaw, (float) lantern.pitch, (float) lantern.roll);
        Vector3f scratch = SCRATCH;
        Vec3[][] paper = near ? NEAR_PAPER : MID_PAPER;
        int[][] colors = near ? NEAR_COLORS : MID_COLORS;
        double pressure = 0.96 + lantern.heat * 0.055 + 0.012 * Math.sin(t * 2.2);
        for (int ring = 0; ring < RINGS.length; ring++) {
            double y = RINGS[ring];
            double shoulder = Math.clamp((y + 0.53) / 0.9, 0, 1);
            for (int i = 0; i < sides; i++) {
                double angle = Math.PI * 2 * i / sides;
                double crease = Math.sin(angle * 9 + y * 13 + lantern.phase) * 0.62
                    + Math.sin(angle * 15 - y * 19 + lantern.phase * 2) * 0.38;
                double flutter = Math.sin(t * 3.2 + angle * 2 - y * 7) * 0.012;
                double seam = 0.011 * Math.cos(angle * 8) - 0.007 * Math.cos(angle * 16);
                double radius = WIDTHS[ring] * (1 + shoulder * (pressure - 1 + crease * 0.022 + flutter + seam));
                double x = Math.cos(angle) * radius;
                double z = Math.sin(angle) * radius;
                double crown = Math.max(0, y - 0.37) * 0.04 * Math.sin(angle + lantern.phase);
                paper[ring][i] = point(center, rotation, scratch, scale, x, y + crown, z);

                double sourceDistance = x * x + z * z + Math.pow(y + 0.46, 2);
                float glow = (float) (flicker / (1 + 7.5 * sourceDistance));
                int amber = Color.lerp(0xFFAD4C26, 0xFFFFAB58, Math.clamp(glow * 1.52f, 0, 1));
                int lit = Color.lerp(amber, 0xFFFFE7B4, Math.clamp((glow - 0.32f) * 2.9f, 0, 1));
                float grain = (float) (0.95 + crease * 0.09 + shoulder * 0.055 * Math.cos(angle * 2));
                if (i % (sides / 4) == 0) grain *= 0.87f;
                colors[ring][i] = Color.withAlpha(ColorFx.shade(lit, grain), fade);
            }
        }

        Vec3 crown = point(center, rotation, scratch, scale, 0, 0.61, 0);
        int last = RINGS.length - 1;
        int rimColor = Color.withAlpha(0xFF8D511F, fade);
        int rimLight = Color.withAlpha(0xFFD49440, fade);
        Vec3 opening = point(center, rotation, scratch, scale, 0, -0.53, 0);
        Vec3 rimUp = point(center, rotation, scratch, scale, 0, -0.517, 0).subtract(opening);
        for (int i = 0; i < sides; i++) {
            int next = (i + 1) % sides;
            for (int ring = 0; ring < last; ring++) {
                body.quad(paper[ring][i], colors[ring][i], paper[ring][next], colors[ring][next],
                    paper[ring + 1][next], colors[ring + 1][next], paper[ring + 1][i], colors[ring + 1][i]);
            }
            body.triangle(crown, Color.withAlpha(0xFFAF4A1A, fade), paper[last][i], colors[last][i], paper[last][next], colors[last][next]);
            Vec3 a = paper[0][i], b = paper[0][next];
            body.quad(a, rimColor, b, rimColor, b.add(rimUp), rimLight, a.add(rimUp), rimLight);
            body.quad(a, rimColor, a.lerp(opening, 0.065), rimLight, b.lerp(opening, 0.065), rimLight, b, rimColor);
        }

        Vec3 x = point(center, rotation, scratch, scale, 1, -0.53, 0).subtract(opening);
        Vec3 z = point(center, rotation, scratch, scale, 0, -0.53, 1).subtract(opening);
        Vec3 up = rimUp.scale(1 / 0.013);
        JapanFx.box(body, opening, x.scale(0.223), up.scale(0.003), z.scale(0.003), rimLight);
        JapanFx.box(body, opening, x.scale(0.003), up.scale(0.003), z.scale(0.223), rimLight);
        JapanFx.box(body, opening.add(up.scale(0.01)), x.scale(0.039), up.scale(0.014), z.scale(0.037),
            Color.withAlpha(0xFF69381C, fade));

        Vec3 flame = opening.add(up.scale(0.033));
        if (flicker > 0.012f) {
            float alpha = fade * flicker;
            Vec3 draft = new Vec3(lantern.draft.x, 0, lantern.draft.z).scale(scale * 0.032);
            flameTongue(light, flame, x, z, draft, scale, 0.056, 0.25, t, 0.3, alpha, 0xFFFF8826);
            flameTongue(light, flame, x, z, draft, scale, 0.035, 0.19, t, 2.45, alpha * 0.76f, 0xFFFFAC41);
            flameTongue(light, flame, x, z, draft, scale, 0.028, 0.147, t, 4.55, alpha, 0xFFFFE8A1);
            JapanFx.glow(light, camera, flame.add(0, scale * 0.057, 0), scale * 0.115, Color.withAlpha(FLAME, 0.30f * alpha));
            JapanFx.glow(light, camera, center.add(0, -scale * 0.19, 0), scale * 0.58, Color.withAlpha(0xFFFFBD56, 0.074f * alpha));
        }
    }

    private static void drawFarLantern(World3D.Mesh light, Vec3 camera, Vec3 center, double scale, float fade, float flicker) {
        float alpha = fade * Math.max(flicker, 0.35f);
        JapanFx.glow(light, camera, center, scale * 0.42, Color.withAlpha(0xFFFFB45A, 0.55f * alpha));
        JapanFx.glow(light, camera, center.add(0, -scale * 0.25, 0), scale * 0.16, Color.withAlpha(FLAME, 0.7f * alpha));
    }

    private static final double[] FLAME_PROFILE = { 0.45, 0.95, 0.79, 0.42, 0 };

    private static void flameTongue(World3D.Mesh mesh, Vec3 base, Vec3 right, Vec3 forward, Vec3 draft, double scale, double radius,
                                    double height, double time, double phase, float alpha, int orange) {
        final int sides = 7;
        double pulse = 0.88 + 0.17 * Math.sin(time * (11 + phase) + phase) + 0.07 * Math.sin(time * 26 - phase);
        Vec3[] lower = null;
        int lowerColor = 0;
        for (int ring = 0; ring < FLAME_PROFILE.length; ring++) {
            double h = ring / (double) (FLAME_PROFILE.length - 1);
            double turn = phase + time * (3.1 + phase * 0.48) - h * 2.7;
            double bend = h * h * height * (0.31 + 0.10 * Math.sin(time * 8 + phase));
            Vec3 center = base.add(0, height * scale * h * pulse, 0).add(draft.scale(h * h))
                .add(right.scale(Math.cos(turn) * bend)).add(forward.scale(Math.sin(turn) * bend));
            float opacity = (float) (ring == 0 ? 0.52 : 0.79 * Math.pow(1 - h, 0.72));
            int core = Color.lerp(0xFFFFF5CB, orange, (float) Math.clamp((h - 0.18) * 1.65, 0, 1));
            int color = Color.withAlpha(core, alpha * opacity);
            Vec3[] upper = new Vec3[sides];
            for (int i = 0; i < sides; i++) {
                double angle = i * Math.PI * 2 / sides + phase * 0.4;
                double width = radius * FLAME_PROFILE[ring] * (0.92 + 0.11 * Math.sin(3 * angle + time * 9 - h * 6));
                upper[i] = center.add(right.scale(Math.cos(angle) * width)).add(forward.scale(Math.sin(angle) * width));
            }
            if (lower != null) {
                for (int i = 0; i < sides; i++) {
                    int next = (i + 1) % sides;
                    mesh.quad(lower[i], lowerColor, lower[next], lowerColor, upper[next], color, upper[i], color);
                }
            }
            lower = upper;
            lowerColor = color;
        }
    }

    private static Vec3 point(Vec3 center, Quaternionf rotation, Vector3f scratch, double scale, double x, double y, double z) {
        rotation.transform(scratch.set((float) (x * scale), (float) (y * scale * STRETCH), (float) (z * scale)));
        return center.add(scratch.x, scratch.y, scratch.z);
    }


    private void spawnEmber(Vec3 position, Vec3 draft, ThreadLocalRandom random) {
        Ember ember = new Ember();
        double angle = random.nextDouble(Math.PI * 2), speed = random.nextDouble(0.16, 0.65);
        ember.position = position.add(Math.cos(angle) * 0.023, random.nextDouble(-0.027, 0.033), Math.sin(angle) * 0.023);
        ember.velocity = draft.scale(0.48).add(Math.cos(angle) * speed, random.nextDouble(-0.60, 0.20), Math.sin(angle) * speed);
        ember.phase = random.nextFloat(0, (float) (Math.PI * 2));
        ember.drag = random.nextFloat(1.3f, 2.4f);
        ember.life = random.nextFloat(0.58f, 1.55f);
        embers.add(ember);
    }

    private void drawEmbers(Minecraft mc, World3D.Mesh light, Vec3 camera, float delta) {
        var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
        double wind = 0.22 + SeasonGrade.windAmount() * 0.92;
        for (var iterator = embers.iterator(); iterator.hasNext();) {
            Ember ember = iterator.next();
            ember.age += delta;
            BlockPos before = BlockPos.containing(ember.position);
            if (ember.age >= ember.life || !mc.level.hasChunkAt(before)) {
                iterator.remove();
                continue;
            }
            double beat = time * 2.8 + ember.phase;
            ember.velocity = ember.velocity.scale(Math.exp(-delta * ember.drag))
                .add(Math.sin(beat) * wind * delta, -delta * 1.8, Math.cos(beat * 1.31) * wind * delta);
            Vec3 next = ember.position.add(ember.velocity.scale(delta));
            if (delta > 0 && (!before.equals(BlockPos.containing(next)) || !mc.level.getBlockState(before).isAir())) {
                if (mc.level.clip(new ClipContext(ember.position, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.ANY, mc.player)).getType() != HitResult.Type.MISS) {
                    iterator.remove();
                    continue;
                }
            }
            ember.position = next;
            if (frustum != null && !frustum.isVisible(new AABB(next, next).inflate(0.22))) continue;
            float remaining = 1 - ember.age / ember.life;
            int color = Color.withAlpha(Color.lerp(0xFFFF8228, FLAME, remaining), remaining * 0.9f);
            Vec3 tail = ember.position.subtract(ember.velocity.scale(0.085));
            JapanFx.streak(light, camera, ember.position, tail, 0.023 * remaining, color, Color.withAlpha(color, 0));
        }
    }
}
