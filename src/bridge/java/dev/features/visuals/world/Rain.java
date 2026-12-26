package dev.features.visuals.world;

import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.world.ColorFx;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class Rain extends Module {
    private static final double NEAR_FADE_START = 0.3;
    private static final double NEAR_FADE_LENGTH = 0.6;
    private static final double GRAVITY = 22.0;
    private static final double TERMINAL_VELOCITY = 34.0;
    private static final int RIPPLE_SEGMENTS = 14;
    private static final int MAX_DROPS = 4200;
    private static final int MAX_MIST = 90;
    private static final List<String> COLORS;

    static {
        List<String> colors = new ArrayList<>();
        colors.add("Realistic");
        colors.addAll(ColorFx.STYLES);
        COLORS = List.copyOf(colors);
    }

    private final ModeSetting preset = add(new ModeSetting("Preset", "How heavy the rain is", "Rain", List.of("Drizzle", "Rain", "Downpour", "Storm")));
    private final NumberSetting density = add(new NumberSetting("Density", "How many drops fall", 1, 0.1, 3, 0.05));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far around you it rains, in blocks", 26, 8, 64, 1));
    private final NumberSetting altitude = add(new NumberSetting("Altitude", "How high above you the drops start", 16, 6, 40, 1));
    private final NumberSetting dropSize = add(new NumberSetting("Drop Size", "", 1, 0.3, 2.5, 0.05));
    private final NumberSetting fallSpeed = add(new NumberSetting("Fall Speed", "", 1, 0.3, 2.5, 0.05));
    private final NumberSetting wind = add(new NumberSetting("Wind", "How hard the wind blows", 1, 0, 3, 0.05));
    private final NumberSetting opacity = add(new NumberSetting("Opacity", "", 1, 0.1, 2, 0.05));
    private final BooleanSetting splashes = add(new BooleanSetting("Splashes", "Ripples and crowns where the drops land", true));
    private final BooleanSetting droplets = add(new BooleanSetting("Splash Droplets", "Droplets fly out of the splashes", true).visibleWhen(splashes::isEnabled));
    private final BooleanSetting groundMist = add(new BooleanSetting("Ground Mist", "A mist over the ground", true));
    private final BooleanSetting lightning = add(new BooleanSetting("Lightning", "Flashes of a storm", false));
    private final BooleanSetting skyCheck = add(new BooleanSetting("Sky Check", "No rain under a roof", true));
    private final BooleanSetting onlyWhenRaining = add(new BooleanSetting("Only When Raining", "Only while it rains in the world", false));
    private final ModeSetting style = add(new ModeSetting("Color", "Realistic water, Japanese palettes, one color, two flowing colors or a rainbow", "Realistic", COLORS));
    private final ColorSetting color = add(new ColorSetting("Color 1", "", 0xFFBFD8E6).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFF9FC4FF).visibleWhen(() -> style.is("Gradient")));

    private final List<Drop> drops = new ArrayList<>();
    private final List<Splash> splashList = new ArrayList<>();
    private final List<Droplet> dropletList = new ArrayList<>();
    private final List<Mist> mistList = new ArrayList<>();

    private final Map<Long, Integer> groundCache = new HashMap<>();
    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
    private final Random random = new Random();

    private long lastFrame;
    private float openShare = 1;
    private float clock;
    private float flash;
    private float nextFlashIn = 9;
    private int cacheTicks;

    public Rain() {
        super("Rain", "Realistic rain with splashes, mist and lightning", Category.RENDER);
    }

    @Override
    protected void onEnable() {
        lastFrame = 0;
        clearAll();
    }

    @Override
    protected void onDisable() {
        clearAll();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        clearAll();
    }

    private void clearAll() {
        drops.clear();
        splashList.clear();
        dropletList.clear();
        mistList.clear();
        groundCache.clear();
        flash = 0;
        openShare = 1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++cacheTicks > 30) {
            cacheTicks = 0;
            groundCache.clear();
        }
    }

    private float presetDensity() {
        return switch (preset.get()) {
            case "Drizzle" -> 0.45f;
            case "Downpour" -> 1.9f;
            case "Storm" -> 2.8f;
            default -> 1;
        };
    }

    private float presetWind() {
        return switch (preset.get()) {
            case "Drizzle" -> 0.5f;
            case "Downpour" -> 1.35f;
            case "Storm" -> 2.4f;
            default -> 1;
        };
    }

    private float presetMass() {
        return switch (preset.get()) {
            case "Drizzle" -> 0.55f;
            case "Downpour" -> 1.25f;
            case "Storm" -> 1.5f;
            default -> 1;
        };
    }

    private int targetDropCount() {
        float r = radius.getFloat();
        int count = (int) (r * r * 0.0155f * density.getFloat() * presetDensity() * 26);
        return Mth.clamp(count, 40, MAX_DROPS);
    }

    private int baseColor() {
        if (style.is("Realistic")) return 0xFFC8DCE8;
        return ColorFx.color(style, color, color2, 0.5f, clock);
    }

    private float random(float min, float max) {
        return min + random.nextFloat() * (max - min);
    }

    private int surfaceY(ClientLevel level, int x, int z) {
        long key = (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
        Integer cached = groundCache.get(key);
        if (cached != null) return cached;
        int top = level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) : level.getMinY();
        if (groundCache.size() < 20000) groundCache.put(key, top);
        return top;
    }

    private boolean isBlocking(ClientLevel level, double x, double y, double z) {
        scratch.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        if (!level.hasChunk(scratch.getX() >> 4, scratch.getZ() >> 4)) return false;
        BlockState state = level.getBlockState(scratch);
        if (!state.getFluidState().isEmpty()) return true;
        if (state.isAir()) return false;
        return !state.getCollisionShape(level, scratch).isEmpty();
    }

    private boolean isWater(ClientLevel level, double x, double y, double z) {
        scratch.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        return !level.getBlockState(scratch).getFluidState().isEmpty();
    }

    private boolean skyVisible(ClientLevel level, double x, double y, double z) {
        if (!skyCheck.isEnabled()) return true;
        scratch.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        return level.canSeeSky(scratch);
    }

    private boolean spawnDrop(ClientLevel level, Vec3 center, boolean fromTop) {
        double angle = random.nextDouble() * Math.PI * 2;
        double dist = Math.sqrt(random.nextDouble()) * radius.get();
        double x = center.x + Math.cos(angle) * dist;
        double z = center.z + Math.sin(angle) * dist;
        double y = fromTop ? center.y + altitude.get() * random(0.75f, 1) : center.y + random(-4, altitude.getFloat());
        if (!skyVisible(level, x, y, z)) return false;

        Drop drop = new Drop();
        drop.x = x;
        drop.y = y;
        drop.z = z;
        drop.mass = random(0.6f, 1.4f) * presetMass();
        drop.vy = -random(6, 11) * drop.mass;
        drop.phase = random(0, 62.8f);
        drop.brightness = random(0.55f, 1);
        drop.columnX = Mth.floor(x);
        drop.columnZ = Mth.floor(z);
        drop.ground = surfaceY(level, drop.columnX, drop.columnZ);
        drops.add(drop);
        return true;
    }

    private void updateDrops(ClientLevel level, Vec3 center, float dt) {
        int target = Math.max(1, Math.round(targetDropCount() * openShare));
        float keep = radius.getFloat() + 6;
        double bottom = center.y - altitude.get() - 12;
        drops.removeIf(d -> {
            double dx = d.x - center.x;
            double dz = d.z - center.z;
            return d.dead || dx * dx + dz * dz > keep * keep || d.y < bottom;
        });

        boolean fill = drops.size() < target / 2;
        int tries = Math.min(Math.max(0, target - drops.size()), fill ? 900 : 260);
        int landed = 0;
        for (int i = 0; i < tries; i++) {
            if (spawnDrop(level, center, !fill)) landed++;
        }
        if (tries > 0) openShare += ((float) landed / tries - openShare) * Math.min(1, tries / 200f);
        openShare = Math.max(0.02f, openShare);

        float speedMul = fallSpeed.getFloat();
        float windMul = wind.getFloat() * presetWind();
        for (Drop d : drops) {
            double gust = 0.65 + 0.35 * Math.sin(clock * 0.55 + d.phase * 0.15) + 0.18 * Math.sin(clock * 1.7 + d.phase);
            double windX = windMul * 3.1 * gust;
            double windZ = windMul * 1.7 * Math.sin(clock * 0.31 + d.phase * 0.05) * gust;

            double drag = 1 - Math.min(0.92, Math.abs(d.vy) / (TERMINAL_VELOCITY * d.mass));
            d.vy -= GRAVITY * d.mass * drag * dt;
            if (d.vy < -TERMINAL_VELOCITY * d.mass) d.vy = -TERMINAL_VELOCITY * d.mass;
            d.vx += (windX - d.vx) * Math.min(1, dt * 3.2);
            d.vz += (windZ - d.vz) * Math.min(1, dt * 3.2);

            double nx = d.x + d.vx * dt * speedMul;
            double ny = d.y + d.vy * dt * speedMul;
            double nz = d.z + d.vz * dt * speedMul;

            int columnX = Mth.floor(nx);
            int columnZ = Mth.floor(nz);
            if (columnX != d.columnX || columnZ != d.columnZ) {
                d.columnX = columnX;
                d.columnZ = columnZ;
                d.ground = surfaceY(level, columnX, columnZ);
                if (skyCheck.isEnabled() && ny < d.ground - 0.05) {
                    d.dead = true;
                    continue;
                }
            }

            if (ny <= d.ground + 2.5) {
                if (isBlocking(level, nx, ny, nz)) {
                    if (splashes.isEnabled()) addSplash(level, nx, ny, nz, d);
                    d.dead = true;
                    continue;
                }
                if (ny <= d.ground - 3) d.dead = true;
            }
            d.x = nx;
            d.y = ny;
            d.z = nz;
        }
    }

    private void addSplash(ClientLevel level, double x, double y, double z, Drop d) {
        if (splashList.size() > 700) return;
        double impactY = Math.floor(y) + 1.0005;
        Splash splash = new Splash();
        splash.x = x;
        splash.y = impactY;
        splash.z = z;
        splash.maxLife = random(0.30f, 0.52f);
        splash.scale = (float) (0.32 + 0.22 * d.mass);
        splash.water = isWater(level, x, y - 0.15, z);
        splashList.add(splash);

        if (!droplets.isEnabled() || dropletList.size() > 1400) return;
        int shards = splash.water ? 4 : 3;
        for (int i = 0; i < shards; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            double speed = random(1.1f, 2.6f) * d.mass;
            Droplet drop = new Droplet();
            drop.x = x;
            drop.y = impactY + 0.02;
            drop.z = z;
            drop.vx = Math.cos(a) * speed * 0.45 + d.vx * 0.08;
            drop.vz = Math.sin(a) * speed * 0.45 + d.vz * 0.08;
            drop.vy = random(1.9f, 4.1f);
            drop.maxLife = random(0.28f, 0.5f);
            dropletList.add(drop);
        }
    }

    private void updateDroplets(float dt) {
        dropletList.removeIf(dr -> {
            dr.life += dt;
            if (dr.life >= dr.maxLife) return true;
            dr.vy -= GRAVITY * 0.55 * dt;
            dr.x += dr.vx * dt;
            dr.y += dr.vy * dt;
            dr.z += dr.vz * dt;
            return false;
        });
    }

    private void updateSplashes(float dt) {
        splashList.removeIf(s -> (s.life += dt) >= s.maxLife);
    }

    private void updateMist(ClientLevel level, Vec3 center, float dt) {
        if (!groundMist.isEnabled()) {
            mistList.clear();
            return;
        }
        int target = (int) Mth.clamp(22 * density.getFloat() * presetDensity(), 6, MAX_MIST);
        float r = radius.getFloat();
        mistList.removeIf(m -> {
            m.life += dt;
            m.x += m.vx * dt;
            m.z += m.vz * dt;
            double dx = m.x - center.x;
            double dz = m.z - center.z;
            return m.life > m.maxLife || dx * dx + dz * dz > r * r;
        });
        while (mistList.size() < target) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = Math.sqrt(random.nextDouble()) * r * 0.85;
            Mist m = new Mist();
            m.x = center.x + Math.cos(angle) * dist;
            m.z = center.z + Math.sin(angle) * dist;
            m.y = surfaceY(level, Mth.floor(m.x), Mth.floor(m.z)) + random(0.05f, 0.9f);
            m.size = random(2.2f, 5.6f);
            m.maxLife = random(2.4f, 5.5f);
            m.life = random(0, 1);
            m.vx = random(-0.35f, 0.35f) * wind.getFloat();
            m.vz = random(-0.35f, 0.35f) * wind.getFloat();
            mistList.add(m);
        }
    }

    private void updateLightning(float dt) {
        if (!lightning.isEnabled()) {
            flash = 0;
            return;
        }
        flash = Math.max(0, flash - dt * 3.4f);
        nextFlashIn -= dt;
        if (nextFlashIn <= 0) {
            flash = random(0.55f, 1);
            nextFlashIn = random(6, 16);
        }
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (onlyWhenRaining.isEnabled() && !level.isRaining()) {
            clearAll();
            return;
        }

        long now = System.nanoTime();
        if (lastFrame == 0) lastFrame = now;
        float dt = Mth.clamp((now - lastFrame) / 1.0e9f, 0, 0.05f);
        lastFrame = now;
        clock += dt;

        Vec3 cam = event.world.camera();
        updateDrops(level, cam, dt);
        updateSplashes(dt);
        updateDroplets(dt);
        updateMist(level, cam, dt);
        updateLightning(dt);
        if (drops.isEmpty() && splashList.isEmpty() && dropletList.isEmpty() && mistList.isEmpty()) return;

        int base = baseColor();
        float ambient = Mth.clamp(level.getMaxLocalRawBrightness(BlockPos.containing(cam)) / 15f, 0.3f, 1);
        float alphaMul = opacity.getFloat() * Mth.clamp(ambient + flash * 0.9f, 0, 1.65f);
        Vec3 right = horizontalRight(mc);
        var cameraForward = mc.gameRenderer.mainCamera().forwardVector();
        Vec3 forward = new Vec3(cameraForward.x(), cameraForward.y(), cameraForward.z());

        World3D.Mesh fill = event.world.mesh(World3D.Layer.FILL);
        World3D.Mesh glow = event.world.mesh(World3D.Layer.GLOW);
        if (groundMist.isEnabled()) drawMist(fill, right, base, alphaMul);
        drawStreaks(fill, glow, cam, forward, base, alphaMul);
        if (splashes.isEnabled()) drawRipples(fill, base, alphaMul);
        fill.submit();

        if (splashes.isEnabled()) {
            drawCrowns(glow, right, base, alphaMul);
            if (droplets.isEnabled()) drawDroplets(glow, cam, base, alphaMul);
        }
        glow.submit();
    }

    private static Vec3 horizontalRight(Minecraft mc) {
        double yaw = Math.toRadians(mc.gameRenderer.mainCamera().yRot());
        return new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
    }

    private static void taper(World3D.Mesh mesh, Vec3 camera, Vec3 from, Vec3 to, double widthFrom, double widthTo, int colorFrom, int colorTo) {
        Vec3 direction = to.subtract(from);
        if (direction.lengthSqr() < 1.0e-10) return;
        Vec3 side = direction.cross(camera.subtract(from.add(to).scale(0.5)));
        if (side.lengthSqr() < 1.0e-10) return;
        side = side.normalize();
        Vec3 a = side.scale(widthFrom / 2);
        Vec3 b = side.scale(widthTo / 2);
        mesh.quad(from.subtract(a), colorFrom, to.subtract(b), colorTo, to.add(b), colorTo, from.add(a), colorFrom);
    }

    private void drawStreaks(World3D.Mesh fill, World3D.Mesh glow, Vec3 cam, Vec3 forward, int base, float alphaMul) {
        float sizeMul = dropSize.getFloat();
        float r = radius.getFloat();
        float fadeStart = r * 0.62f;
        for (Drop d : drops) {
            double dx = d.x - cam.x;
            double dy = d.y - cam.y;
            double dz = d.z - cam.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > r + 4) continue;
            float distanceFade = dist <= fadeStart ? 1 : 1 - Mth.clamp((float) ((dist - fadeStart) / (r - fadeStart + 1)), 0, 1);
            if (distanceFade <= 0.02f) continue;
            double speed = Math.sqrt(d.vx * d.vx + d.vy * d.vy + d.vz * d.vz);
            if (speed < 1.0e-4) continue;

            double length = Mth.clamp(speed * 0.055 * sizeMul, 0.16, 2.6);
            Vec3 dir = new Vec3(d.vx / speed, d.vy / speed, d.vz / speed);
            double nearest = dx * forward.x + dy * forward.y + dz * forward.z
                - Math.abs(dir.dot(forward)) * length * 0.5;
            float nearFade = Mth.smoothstep((float) Mth.clamp((nearest - NEAR_FADE_START) / NEAR_FADE_LENGTH, 0.0, 1.0));
            float strength = alphaMul * d.brightness * distanceFade * nearFade;
            float alpha = Math.min(strength * 0.42f, 0.95f);
            if (alpha <= 0.006f) continue;

            double width = (0.014 + 0.019 * d.mass) * sizeMul;
            Vec3 center = new Vec3(d.x, d.y, d.z);
            Vec3 half = dir.scale(length / 2);
            Vec3 head = center.add(half);
            Vec3 tail = center.subtract(half);
            int clear = Color.withAlpha(base, 0);
            taper(fill, cam, tail, head, width * 0.35, width, clear, Color.withAlpha(base, alpha));
            taper(fill, cam, tail, head, width * 1.3, width * 2.6, clear, Color.withAlpha(base, alpha * 0.22f));

            float highlight = Math.min(strength * 0.30f, 0.95f);
            if (highlight > 0.006f) {
                double glowWidth = width * 0.45;
                taper(glow, cam, tail, head, glowWidth * 0.35, glowWidth, clear, Color.withAlpha(base, highlight));
                Vec3 lens = head.subtract(dir.scale(length * 0.34));
                taper(glow, cam, lens, head, glowWidth * 1.25, glowWidth * 1.25, 0x00FFFFFF, Color.withAlpha(0xFFFFFFFF, highlight * 0.85f));
            }
        }
    }

    private void drawRipples(World3D.Mesh mesh, int base, float alphaMul) {
        for (Splash s : splashList) {
            float progress = Mth.clamp(s.life / s.maxLife, 0, 1);
            float eased = 1 - (1 - progress) * (1 - progress);
            float outer = s.scale * (0.18f + eased * (s.water ? 1.35f : 0.85f));
            float inner = outer * (0.55f + 0.35f * eased);
            float alpha = alphaMul * (1 - progress) * (s.water ? 0.5f : 0.38f);
            if (alpha <= 0.01f) continue;
            int in = Color.withAlpha(base, Math.min(alpha, 1));
            int out = Color.withAlpha(base, 0);
            for (int seg = 0; seg < RIPPLE_SEGMENTS; seg++) {
                double a0 = Math.PI * 2 / RIPPLE_SEGMENTS * seg;
                double a1 = Math.PI * 2 / RIPPLE_SEGMENTS * (seg + 1);
                double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
                mesh.quad(new Vec3(s.x + c0 * inner, s.y, s.z + s0 * inner), in,
                    new Vec3(s.x + c1 * inner, s.y, s.z + s1 * inner), in,
                    new Vec3(s.x + c1 * outer, s.y, s.z + s1 * outer), out,
                    new Vec3(s.x + c0 * outer, s.y, s.z + s0 * outer), out);
            }
        }
    }

    private void drawCrowns(World3D.Mesh mesh, Vec3 right, int base, float alphaMul) {
        for (Splash s : splashList) {
            float progress = Mth.clamp(s.life / s.maxLife, 0, 1);
            if (progress > 0.55f) continue;
            float local = progress / 0.55f;
            float height = s.scale * 0.55f * (float) Math.sin(local * Math.PI);
            float alpha = alphaMul * (1 - local) * 0.32f;
            if (alpha <= 0.01f || height <= 0.005f) continue;
            double w = s.scale * 0.16;
            Vec3 foot = new Vec3(s.x, s.y, s.z);
            Vec3 top = foot.add(0, height, 0);
            int color = Color.withAlpha(base, Math.min(alpha, 1));
            int clear = Color.withAlpha(base, 0);
            mesh.quad(top.subtract(right.scale(w * 0.25)), clear, top.add(right.scale(w * 0.25)), clear,
                foot.add(right.scale(w)), color, foot.subtract(right.scale(w)), color);
        }
    }

    private void drawDroplets(World3D.Mesh mesh, Vec3 cam, int base, float alphaMul) {
        float sizeMul = dropSize.getFloat();
        for (Droplet d : dropletList) {
            float progress = Mth.clamp(d.life / d.maxLife, 0, 1);
            float alpha = alphaMul * (1 - progress) * 0.5f;
            if (alpha <= 0.01f) continue;
            double speed = Math.sqrt(d.vx * d.vx + d.vy * d.vy + d.vz * d.vz);
            if (speed < 1.0e-4) continue;
            double length = Mth.clamp(speed * 0.03 * sizeMul, 0.04, 0.4);
            double width = 0.016 * sizeMul;
            Vec3 dir = new Vec3(d.vx / speed, d.vy / speed, d.vz / speed);
            Vec3 center = new Vec3(d.x, d.y, d.z);
            taper(mesh, cam, center.subtract(dir.scale(length / 2)), center.add(dir.scale(length / 2)), width * 0.8, width * 2,
                Color.withAlpha(base, 0), Color.withAlpha(base, Math.min(alpha, 1)));
        }
    }

    private void drawMist(World3D.Mesh mesh, Vec3 right, int base, float alphaMul) {
        for (Mist mist : mistList) {
            float progress = Mth.clamp(mist.life / mist.maxLife, 0, 1);
            float alpha = alphaMul * (float) Math.sin(progress * Math.PI) * 0.05f;
            if (alpha <= 0.004f) continue;
            double half = mist.size * 0.5;
            Vec3 foot = new Vec3(mist.x, mist.y, mist.z);
            Vec3 top = foot.add(0, mist.size * 0.42, 0);
            int color = Color.withAlpha(base, alpha);
            int clear = Color.withAlpha(base, 0);
            mesh.quad(top.subtract(right.scale(half)), clear, top.add(right.scale(half)), clear,
                foot.add(right.scale(half)), color, foot.subtract(right.scale(half)), color);
        }
    }

    private static final class Drop {
        double x, y, z;
        double vx, vy, vz;
        double mass = 1;
        double ground;
        int columnX, columnZ;
        float phase;
        float brightness = 1;
        boolean dead;
    }

    private static final class Droplet {
        double x, y, z;
        double vx, vy, vz;
        float life;
        float maxLife = 0.4f;
    }

    private static final class Splash {
        double x, y, z;
        float life;
        float maxLife = 0.4f;
        float scale = 0.4f;
        boolean water;
    }

    private static final class Mist {
        double x, y, z;
        double vx, vz;
        float size = 3;
        float life;
        float maxLife = 4;
    }
}
