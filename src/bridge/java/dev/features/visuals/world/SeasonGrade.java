package dev.features.visuals.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.gfx.world.Projector;
import dev.gfx.world.WorldFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Arrays;

public final class SeasonGrade {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath("ruhtles", "season_grade");
    public static final Identifier MATERIALS = Identifier.fromNamespaceAndPath("ruhtles", "textures/effect/season_materials.png");
    private static final int SIZE = 128;
    private static final int NO_SURFACE = 65535;

    private static final float[] WEIGHTS = new float[4];
    private static final float[] FROM = new float[4];
    private static int target = -1;
    private static float elapsed;
    private static float blendDuration;
    private static float clock;
    private static float cloudClock;
    private static float storm;
    private static float clouds;
    private static float rain;
    private static float wetness;
    private static boolean weatherReady;
    private static int shaderStyle;

    private static final WeatherProfile CLEAR = new WeatherProfile(0, 0, 0);
    private static final WeatherProfile CLOUDY = new WeatherProfile(0.82f, 0, 0.22f);
    private static final WeatherProfile RAIN = new WeatherProfile(0.86f, 0.77f, 0.33f);
    private static final WeatherProfile THUNDER = new WeatherProfile(1, 0.94f, 0.66f);
    private static final WeatherProfile HURRICANE = new WeatherProfile(1, 1, 1);
    private static final WeatherProfile BLIZZARD = new WeatherProfile(0.96f, 0.91f, 0.95f);
    private static float exposure = 1;
    private static float openSky = 1;
    private static boolean grade;
    private static boolean active;
    private static boolean scenery;
    private static boolean failed;
    private static DynamicTexture materials;
    private static WeakReference<ClientLevel> materialLevel;
    private static int originX, originZ, minY, scanTick;

    private record WeatherProfile(float cloudCover, float precipitation, float wind) {}

    private SeasonGrade() {
    }

    public static @Nullable Identifier activeEffect() {
        return active && !failed && Minecraft.getInstance().level != null ? EFFECT : null;
    }

    public static boolean sceneryActive() {
        return scenery && !failed;
    }

    static float rainAmount() {
        return rain;
    }

    static float windAmount() {
        return storm;
    }

    static boolean available() {
        return !failed;
    }

    static float snowAmount(boolean winter) {
        return sceneryActive() && target >= 0 ? WEIGHTS[3] : winter ? 1 : 0;
    }

    public static void reportFailure() {
        failed = true;
        clear();
    }

    static void clear() {
        active = scenery = grade = false;
        openSky = exposure = 1;
        elapsed = clock = cloudClock = storm = clouds = rain = wetness = 0;
        weatherReady = false;
        target = -1;
        Arrays.fill(WEIGHTS, 0);
        materialLevel = null;
    }

    static void prepare(Minecraft mc) {
        if (active && !failed && mc.level != null) {
            WorldFx.prepareTexture(mc);
            updateMaterials(mc.level, mc.gameRenderer.mainCamera().position(), mc.player == null ? 0 : mc.player.tickCount);
        }
    }

    static void update(Minecraft mc, AmbientSeasons.Season season, String weather, String lighting, boolean enableScenery,
                       int style, float duration, float partialTicks, float delta) {
        scenery = enableScenery && season != AmbientSeasons.Season.CUSTOM && !failed;
        shaderStyle = style;
        grade = !lighting.equals("Off");
        active = !failed && (scenery || grade && (season != AmbientSeasons.Season.CUSTOM || !weather.equals("Seasonal") || !lighting.equals("Seasonal")));
        if (mc.level == null) return;
        updateWeather(mc.level, season, weather, partialTicks, delta);
        if (!active) {
            if (target != season.ordinal()) target = -1;
            return;
        }
        var camera = mc.gameRenderer.mainCamera();
        float outside = mc.level.getBrightness(LightLayer.SKY, BlockPos.containing(camera.position())) / 15f;
        if (camera.getFluidInCamera() != FogType.NONE) outside *= 0.35f;
        openSky += (outside - openSky) * Math.min(1, delta * 5);
        exposure += ((lighting.equals("Bright") ? 1.16f : lighting.equals("Dark") ? 0.73f : 1) - exposure) * Math.min(1, delta * 3);
        clock += delta;
        cloudClock += delta * (1f + storm * 2.3f + clouds * 0.45f);

        int requested = season.ordinal();
        if (target < 0) {
            target = requested;
            for (int i = 0; i < WEIGHTS.length; i++) WEIGHTS[i] = i + 1 == target ? 1 : 0;
            elapsed = blendDuration = duration;
        } else if (target != requested) {
            System.arraycopy(WEIGHTS, 0, FROM, 0, WEIGHTS.length);
            elapsed = 0;
            blendDuration = duration;
            target = requested;
        }
        if (elapsed < blendDuration) {
            elapsed = Math.min(blendDuration, elapsed + delta);
            float t = elapsed / blendDuration;
            float ease = t * t * (3 - 2 * t);
            for (int i = 0; i < WEIGHTS.length; i++) WEIGHTS[i] = FROM[i] * (1 - ease) + (i + 1 == target ? ease : 0);
        }
        WorldFx.prepareTexture(mc);
        updateMaterials(mc.level, Projector.cameraPos(), mc.player == null ? 0 : mc.player.tickCount);
    }

    private static void updateWeather(ClientLevel level, AmbientSeasons.Season season, String mode, float partialTicks, float delta) {
        WeatherProfile profile = switch (mode) {
            case "Seasonal" -> {
                float localRain = level.getRainLevel(partialTicks);
                float thunder = level.getThunderLevel(partialTicks);
                yield new WeatherProfile(Math.min(1, localRain * 0.86f + thunder * 0.32f), localRain, localRain * 0.29f + thunder * 0.37f);
            }
            case "Cloudy" -> CLOUDY;
            case "Rain" -> RAIN;
            case "Thunder" -> THUNDER;
            case "Hurricane" -> HURRICANE;
            case "Blizzard" -> BLIZZARD;
            case "Cycle" -> cycleWeather(level.getGameTime(), season);
            default -> CLEAR;
        };
        float blend = weatherReady ? (float) -Math.expm1(-delta * 0.72f) : 1;
        clouds += (profile.cloudCover() - clouds) * blend;
        rain += (profile.precipitation() - rain) * blend;
        storm += (profile.wind() - storm) * blend;
        float dryRate = wetness > rain ? 0.065f : 0.43f;
        wetness += (rain - wetness) * (weatherReady ? (float) -Math.expm1(-delta * dryRate) : 1);
        weatherReady = true;
    }

    private static WeatherProfile cycleWeather(long ticks, AmbientSeasons.Season season) {
        // Each weather front lasts 4,000 game ticks. Every season has its own recurring mix.
        int front = Math.floorMod(ticks / 4000, 6);
        return switch (front) {
            case 0 -> CLEAR;
            case 1 -> CLOUDY;
            case 2 -> season == AmbientSeasons.Season.SUMMER ? CLEAR : RAIN;
            case 3 -> season == AmbientSeasons.Season.AUTUMN || season == AmbientSeasons.Season.SUMMER ? THUNDER : RAIN;
            case 4 -> CLOUDY;
            default -> CLEAR;
        };
    }

    private static void updateMaterials(ClientLevel level, Vec3 eye, int tick) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (materials == null) materials = new DynamicTexture(() -> "ruhtles season materials", SIZE, SIZE, true);
        boolean register = textures.getTexture(MATERIALS) != materials;
        if (register) textures.register(MATERIALS, materials);
        if (!scenery || wetness <= 0.003f) {
            materialLevel = null;
            return;
        }
        int x = (int) Math.floor(eye.x), z = (int) Math.floor(eye.z);
        if (!register && materialLevel != null && materialLevel.get() == level && tick >= scanTick && tick - scanTick < 14
            && Math.abs(x - originX - SIZE / 2) < 10 && Math.abs(z - originZ - SIZE / 2) < 10) return;

        materialLevel = new WeakReference<>(level);
        originX = x - SIZE / 2;
        originZ = z - SIZE / 2;
        minY = level.getMinY();
        scanTick = tick;
        NativeImage pixels = materials.getPixels();
        for (int row = 0; row < SIZE; row++) {
            for (int column = 0; column < SIZE; column++) {
                int gx = originX + column, gz = originZ + row;
                int surface = NO_SURFACE;
                if (level.hasChunk(gx >> 4, gz >> 4)) {
                    int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
                    if (top > minY) surface = top - minY;
                }
                pixels.setPixel(column, row, (surface >>> 8) << 24 | surface & 255);
            }
        }
        materials.upload();
    }

    public static void writeWorldParams(NativeImage pixels, Vec3 eye) {
        for (int i = 0; i < WEIGHTS.length; i++) write(pixels, 109 + i, WEIGHTS[i]);
        write(pixels, 113, storm);
        write(pixels, 114, exposure);
        write(pixels, 115, sceneryActive() ? 1 : 0);
        write(pixels, 116, clock);
        write(pixels, 117, (float) (originX - eye.x));
        write(pixels, 118, minY);
        write(pixels, 119, (float) (originZ - eye.z));
        write(pixels, 120, openSky);
        write(pixels, 121, grade ? 1 : 0);
        write(pixels, 122, clouds);
        write(pixels, 123, rain);
        write(pixels, 124, wetness);
        write(pixels, 125, cloudClock);
        write(pixels, 126, shaderStyle);
        write(pixels, 127, dev.gfx.world.SeasonTerrain.ready() ? 1 : 0);
    }

    private static void write(NativeImage pixels, int index, float value) {
        pixels.setPixel(index % WorldFx.WIDTH, index / WorldFx.WIDTH, Float.floatToRawIntBits(value));
    }
}
