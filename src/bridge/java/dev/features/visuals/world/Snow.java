package dev.features.visuals.world;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.world.BlockUpdateEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Pipelines;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.SplittableRandom;
import java.util.List;

public class Snow extends Module {
    private static final float NEAR_SHARE = 0.08f;
    private static final int NEAR_CHUNKS = 2;
    private static final int MAX = 8000;
    private static volatile boolean hidePlants;
    private final LongOpenHashSet snowColumns = new LongOpenHashSet();

    private final ModeSetting season = add(new ModeSetting("Season", "Seasonal weather and terrain colors", "Winter",
        List.of("Winter", "Spring", "Summer", "Autumn", "Classic")));
    private final ModeSetting weather = add(new ModeSetting("Weather", "Follow the world, cycle through weather fronts or choose a preset", "Seasonal",
        List.of("Seasonal", "Cycle", "Clear", "Cloudy", "Rain", "Thunder", "Hurricane", "Blizzard")));
    private final ModeSetting lighting = add(new ModeSetting("Weather Shading", "Color and exposure of the world for the current weather", "Seasonal",
        List.of("Seasonal", "Bright", "Dark", "Off")));
    private final BooleanSetting scenery = add(new BooleanSetting("Seasonal World", "Seasonal shaders for clouds, water and terrain", true)
        .visibleWhen(() -> !season.is("Classic")));
    private final ModeSetting shaderStyle = add(new ModeSetting("Season Shader", "Cloud and water style for the seasonal world",
        "Ruhtles", List.of("Ruhtles", "Double Clouds", "Photon", "Noble", "Storm Clouds"))
        .visibleWhen(() -> !season.is("Classic") && scenery.isEnabled()));
    private final NumberSetting transition = add(new NumberSetting("Season Transition", "Seconds to blend the world between seasons", 4, 0.5, 12, 0.5)
        .visibleWhen(() -> !season.is("Classic") && scenery.isEnabled()));
    private final ModeSetting ground = add(new ModeSetting("Snow Cover", "Snow surface and tracks made by walking", "Deformable",
        List.of("Deformable", "Off")).visibleWhen(() -> season.is("Winter")));
    private final NumberSetting density = add(new NumberSetting("Season Density", "How many seasonal particles are visible", 1, 0.2, 3, 0.1)
        .visibleWhen(() -> !snowflakes()));
    private final NumberSetting count = add(new NumberSetting("Count", "The density of snowfall across the visible world", 2500, 300, MAX, 100));
    private final NumberSetting size = add(new NumberSetting("Size", "", 1, 0.3, 3, 0.05));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast the snow falls", 1, 0.1, 3, 0.05));
    private final NumberSetting wind = add(new NumberSetting("Wind", "How hard the wind carries the snow", 0.6, 0, 4, 0.05));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFFFFFFF));
    private final ModeSetting lanternStyle = add(new ModeSetting("Lantern Style", "Paper and garden lanterns", "All",
        List.of("Off", "Paper", "Garden Lanterns", "All")));
    private final NumberSetting lanternCount = add(new NumberSetting("Lantern Count", "How often lanterns appear in loaded chunks", 16, 4, 80, 1)
        .visibleWhen(() -> !lanternStyle.is("Off")));
    private final NumberSetting lanternSize = add(new NumberSetting("Lantern Size", "", 1, 0.5, 2.5, 0.05)
        .visibleWhen(() -> !lanternStyle.is("Off")));

    private final AmbientSeasons seasons = new AmbientSeasons();
    private final Lanterns lanterns = new Lanterns();
    private SnowCover snowCover;
    private static RenderType type;
    private long lastFrame;
    private long start;
    private double fallen;
    private double driftX;
    private double driftZ;
    private float brightness = 1;

    public Snow() {
        super("Snow", "3D shader snowflakes falling around you", Category.RENDER);
        count.visibleWhen(this::snowflakes);
        size.visibleWhen(this::snowflakes);
        speed.visibleWhen(this::snowflakes);
        wind.visibleWhen(this::snowflakes);
        color.visibleWhen(this::snowflakes);
        lanternStyle.onChange(value -> lanterns.clear());
        lanternCount.onChange(value -> lanterns.clear());
        season.onChange(value -> resetWeather(false));
        weather.onChange(value -> { if (isEnabled()) updateWeather(Minecraft.getInstance()); });
        ground.onChange(value -> resetWeather());
        scenery.onChange(value -> {
            if (isEnabled()) updateWeather(Minecraft.getInstance());
        });
    }

    public static boolean hidesPlants() {
        return hidePlants;
    }

    private static void setHiddenPlants(Minecraft mc, boolean hidden) {
        if (hidePlants == hidden) return;
        hidePlants = hidden;
        if (mc.level != null) mc.levelExtractor.allChanged();
    }

    private static RenderType type() {
        if (type == null) type = RenderType.create("ruhtles_snow", RenderSetup.builder(Pipelines.SNOW).sortOnUpload().createRenderSetup());
        return type;
    }

    @Override
    protected void onEnable() {
        resetWeather();
    }

    private void resetWeather() {
        resetWeather(true);
    }

    private void resetWeather(boolean clearCover) {
        start = System.nanoTime();
        lastFrame = 0;
        fallen = 0;
        driftX = driftZ = 0;
        seasons.clear();
        if (clearCover && snowCover != null) snowCover.clear();
        if (isEnabled()) updateWeather(Minecraft.getInstance());
    }

    @Override
    protected void onDisable() {
        resetWeather();
        lanterns.clear();
        clearPalette(true);
        setHiddenPlants(Minecraft.getInstance(), false);
    }

    private static void clearPalette(boolean refreshChunks) {
        AmbientSeasons.setShaderMaterials(false, refreshChunks);
        AmbientSeasons.setPalette(AmbientSeasons.Season.CUSTOM, refreshChunks);
        AmbientSeasons.setHurricane(false);
        SeasonGrade.clear();
    }

    private boolean snowflakes() {
        return season.is("Winter") || season.is("Classic") && !weather.is("Hurricane");
    }

    private void updateWeather(Minecraft mc) {
        boolean overworld = mc.level != null && Level.OVERWORLD.equals(mc.level.dimension());
        AmbientSeasons.setShaderMaterials(overworld && scenery.isEnabled() && !season.is("Classic") && SeasonGrade.available(), true);
        AmbientSeasons.setPalette(overworld ? AmbientSeasons.Season.fromSetting(season.get()) : AmbientSeasons.Season.CUSTOM, true);
        AmbientSeasons.setHurricane(overworld && weather.is("Hurricane"));
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        resetWeather();
        lanterns.clear();
        SeasonGrade.clear();
        if (Minecraft.getInstance().level == null) clearPalette(false);
        setHiddenPlants(Minecraft.getInstance(), false);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        updateWeather(mc);
        if (mc.level != null && Level.OVERWORLD.equals(mc.level.dimension())) SeasonGrade.prepare(mc);
        boolean winterPlants = AmbientSeasons.palette() == AmbientSeasons.Season.WINTER;
        float cover = SeasonGrade.snowAmount(winterPlants);
        setHiddenPlants(mc, cover >= (hidePlants ? 0.45f : 0.7f));
        if (mc.level == null || mc.player == null || !AmbientSeasons.hasCustomWeather()) return;
        seasons.tick(mc.level);
        boolean winter = AmbientSeasons.palette() == AmbientSeasons.Season.WINTER;
        if ((winter || SeasonGrade.snowAmount(false) > 0.001f) && ground.is("Deformable")) {
            if (snowCover == null) snowCover = new SnowCover();
            snowCover.tick(mc.level, mc.player);
        }
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        if (snowCover != null && ground.is("Deformable")) snowCover.invalidate(event.blockPos);
        if (scenery.isEnabled() && !season.is("Classic")) dev.gfx.world.SeasonWater.invalidate(event.blockPos);
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = System.nanoTime();
        double delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9, 0.1);
        lastFrame = now;
        if (mc.isPaused()) delta = 0;
        if (Level.OVERWORLD.equals(mc.level.dimension())) {
            SeasonGrade.update(mc, AmbientSeasons.palette(), weather.get(), lighting.get(),
                scenery.isEnabled() && !season.is("Classic"), shaderStyle.modes.indexOf(shaderStyle.get()), transition.getFloat(), event.partialTicks, (float) delta);
            if (!lanternStyle.is("Off")) lanterns.render(mc, event, lanternStyle.get(), lanternCount.get(), lanternSize.get(), (float) delta);
        } else SeasonGrade.clear();
        boolean winter = AmbientSeasons.palette() == AmbientSeasons.Season.WINTER;
        float snowAmount = SeasonGrade.snowAmount(winter);
        if (snowAmount > 0.001f && snowCover != null && ground.is("Deformable")) {
            snowCover.render(event.world, event.partialTicks, snowAmount);
        }
        float rain = SeasonGrade.rainAmount();
        float stormWind = SeasonGrade.windAmount();
        boolean blizzard = weather.is("Blizzard") && Level.OVERWORLD.equals(mc.level.dimension());
        if (!winter && !blizzard && (AmbientSeasons.hasCustomWeather() || rain > 0.01f)) {
            seasons.render(mc.level, event.world,
                density.get(), (float) delta, rain, stormWind);
            return;
        }
        if (!winter && !blizzard && (!season.is("Classic") || weather.is("Hurricane"))) return;
        float snowFall = weather.is("Seasonal") ? 1f : Math.clamp(rain * 1.35f, 0f, 1f);
        if (snowFall <= 0.01f) return;
        double seconds = ((now - start) / 1.0e9) % 10_000;

        fallen += 1.1 * speed.get() * delta;
        double heading = seconds * 0.05 + Math.sin(seconds * 0.13) * 0.8;
        double gust = (wind.get() + stormWind * 4.2)
            * (0.75 + 0.25 * Math.sin(seconds * 0.7) + 0.1 * Math.sin(seconds * 2.3));
        driftX += Math.cos(heading) * gust * delta;
        driftZ += Math.sin(heading) * gust * delta;

        var level = mc.level;
        var camera = event.world.camera();
        World3D.loadedColumns(level, snowColumns);
        var frustum = mc.gameRenderer.mainCamera().getCullFrustum();
        int viewWidth = mc.options.getEffectiveRenderDistance() * 2 + 1;
        float storm = 1 + (blizzard ? 0.75f * stormWind : 0);
        int perChunk = Math.max(1, Math.round(count.getFloat() * 2.7f * storm / (viewWidth * viewWidth)));
        int nearPerChunk = Math.max(perChunk, Math.round(count.getFloat() * NEAR_SHARE * storm));
        int cameraChunkX = (int) Math.floor(camera.x) >> 4;
        int cameraChunkZ = (int) Math.floor(camera.z) >> 4;
        int sizeCode = (int) Math.round(size.get() * 100);
        float time = (float) seconds;
        float opacity = (color.getColor() >>> 24) / 255f * snowFall;
        BlockPos head = BlockPos.containing(camera);
        float light = Math.max(level.getBrightness(LightLayer.SKY, head) - level.getSkyDarken(), level.getBrightness(LightLayer.BLOCK, head)) / 15f;
        brightness += (0.3f + 0.7f * light - brightness) * (float) Math.min(1, delta * 3);
        int tint = Color.withAlpha(scale(color.getColor(), brightness), opacity);

        event.world.submitAfterTerrain(type(), (pose, buffer) -> {
            var columns = snowColumns.iterator();
            while (columns.hasNext()) {
                long key = columns.nextLong();
                int chunkX = net.minecraft.world.level.ChunkPos.getX(key);
                int chunkZ = net.minecraft.world.level.ChunkPos.getZ(key);
                int baseX = chunkX << 4, baseZ = chunkZ << 4;
                if (!level.hasChunk(chunkX, chunkZ)) continue;
                if (frustum != null && !frustum.isVisible(new net.minecraft.world.phys.AABB(baseX - 14, level.getMinY(),
                    baseZ - 14, baseX + 30, level.getMaxY() + 26, baseZ + 30))) continue;
                SplittableRandom random = new SplittableRandom(key ^ 0x89F0473B543F78CDL);
                boolean near = Math.max(Math.abs(chunkX - cameraChunkX), Math.abs(chunkZ - cameraChunkZ)) <= NEAR_CHUNKS;
                int flakes = near ? nearPerChunk : perChunk;
                for (int i = 0; i < flakes; i++) {
                    double originX = baseX + random.nextDouble(16);
                    double originZ = baseZ + random.nextDouble(16);
                    double phase = random.nextDouble();
                    double fallRate = random.nextDouble(0.75, 1.55);
                    int seed = random.nextInt(8192);
                    double age = floorMod(fallen * fallRate + phase * 26, 26);
                    double x = originX + Math.sin(age * 0.6 + phase * 6.28) * 0.55 + Math.sin(driftX * 0.13 + phase * 2.0) * age * (0.12 + stormWind * 0.46);
                    double z = originZ + Math.cos(age * 0.5 + phase * 6.28) * 0.55 + Math.sin(driftZ * 0.13 + phase * 2.6) * age * (0.12 + stormWind * 0.46);
                    int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(originX), (int) Math.floor(originZ));
                    double y = ground + 26 - age;
                    int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                    if (!level.hasChunk(bx >> 4, bz >> 4)
                        || y <= level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) + 0.12) continue;
                    float fade = (float) Math.clamp(Math.min(age, 26 - age) * 0.65, 0, 1);
                    int shaded = Color.multiplyAlpha(tint, fade);
                    for (int corner = 0; corner < 8; corner++) {
                        buffer.addVertex((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z),
                            shaded, time, 0, sizeCode << 16, seed << 16 | corner, 0, 1, 0);
                    }
                }
            }
        });
    }

    private static double floorMod(double value, double mod) {
        double r = value % mod;
        return r < 0 ? r + mod : r;
    }

    private static int scale(int argb, float k) {
        int r = Math.round(((argb >> 16) & 0xFF) * k);
        int g = Math.round(((argb >> 8) & 0xFF) * k);
        int b = Math.round((argb & 0xFF) * k);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
