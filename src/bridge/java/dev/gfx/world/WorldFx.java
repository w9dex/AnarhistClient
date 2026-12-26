package dev.gfx.world;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.boot.Ruhtles;
import dev.features.visuals.world.Caustics;
import dev.features.visuals.world.SSR;
import dev.features.visuals.world.SkyShader;
import dev.features.visuals.world.SeasonGrade;
import dev.features.visuals.world.WetWorld;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;

public final class WorldFx {
    private static final int WATER_SHIFT = 12;
    private static final int WATER_REFRESH_TICKS = 40;
    public static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/world_params.png");
    public static final int WIDTH = 64;
    public static final int HEIGHT = 72;
    public static final int SLOTS = 12;
    private static final int GRID = 64;
    private static final float NO_WATER = -9999;

    private static final float[] SLOT_DATA = new float[SLOTS * 32];
    private static final float[] WATER = new float[GRID * GRID];
    private static int waterOriginX;
    private static int waterOriginZ;
    private static @Nullable WeakReference<ClientLevel> waterLevel;
    private static int waterTick;
    private static double encodedWaterEyeY = Double.NaN;
    private static float lowestWater = NO_WATER;
    private static float highestWater = NO_WATER;

    private static @Nullable DynamicTexture texture;
    private static boolean uploaded;
    private static boolean hasPrevious;
    private static final Matrix4f MATRIX = new Matrix4f();
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Matrix4f PREVIOUS = new Matrix4f();
    private static final Matrix4f CELESTIAL = new Matrix4f();
    private static Vec3 previousCamera = Vec3.ZERO;
    private static final float[] COLUMN = new float[16];
    private static long lastUpload;
    private static double speed;

    private WorldFx() {
    }

    public static void newFrame() {
        uploaded = false;
    }

    public static void slot(int index, int i, float value) {
        SLOT_DATA[index * 32 + i] = value;
    }

    public static void slotColor(int index, int i, int rgb) {
        slot(index, i, (rgb >> 16 & 255) / 255f);
        slot(index, i + 1, (rgb >> 8 & 255) / 255f);
        slot(index, i + 2, (rgb & 255) / 255f);
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        prepareTexture(mc);
        if (mc.level == null || mc.player == null || !needsWaterMap()) {
            waterLevel = null;
            return;
        }
        refreshWater(mc.level, mc.player.tickCount, mc.gameRenderer.mainCamera().position());
    }

    public static void prepareTexture(Minecraft mc) {
        if (texture == null) texture = new DynamicTexture(() -> "ruhtles world params", WIDTH, HEIGHT, true);
        if (mc.getTextureManager().getTexture(PARAMS) != texture) mc.getTextureManager().register(PARAMS, texture);
    }

    private static boolean needsWaterMap() {
        var modules = Ruhtles.MODULES;
        return modules != null && (modules.get(SSR.class).isEnabled()
            || modules.get(WetWorld.class).isEnabled() || modules.get(Caustics.class).isEnabled());
    }

    private static void refreshWater(ClientLevel level, int tick, Vec3 position) {
        boolean sameLevel = waterLevel != null && waterLevel.get() == level;
        boolean nearby = Math.abs(position.x - (waterOriginX + GRID / 2)) < WATER_SHIFT
            && Math.abs(position.z - (waterOriginZ + GRID / 2)) < WATER_SHIFT;
        if (sameLevel && nearby && tick >= waterTick && tick - waterTick < WATER_REFRESH_TICKS) return;
        if (!sameLevel) waterLevel = new WeakReference<>(level);
        waterTick = tick;
        scanWater(level, position);
        encodedWaterEyeY = Double.NaN;
    }

    private static void scanWater(ClientLevel level, Vec3 camera) {
        int cx = (int) Math.floor(camera.x);
        int cy = (int) Math.floor(camera.y);
        int cz = (int) Math.floor(camera.z);
        waterOriginX = cx - GRID / 2;
        waterOriginZ = cz - GRID / 2;
        float lowest = Float.POSITIVE_INFINITY;
        float highest = Float.NEGATIVE_INFINITY;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int gz = 0; gz < GRID; gz++) {
            for (int gx = 0; gx < GRID; gx++) {
                int x = waterOriginX + gx;
                int z = waterOriginZ + gz;
                float surface = NO_WATER;
                if (level.hasChunkAt(pos.set(x, cy, z))) {
                    int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                    surface = surfaceAt(level, pos.set(x, top, z));
                    boolean near = Math.abs(gx - GRID / 2) < 20 && Math.abs(gz - GRID / 2) < 20;
                    if (near && (surface == NO_WATER || top - cy > 12)) {
                        for (int y = Math.min(cy + 10, top); y >= cy - 14; y--) {
                            float found = surfaceAt(level, pos.set(x, y, z));
                            if (found != NO_WATER) {
                                surface = found;
                                break;
                            }
                        }
                    }
                }
                WATER[gz * GRID + gx] = surface;
                if (surface != NO_WATER) {
                    lowest = Math.min(lowest, surface);
                    highest = Math.max(highest, surface);
                }
            }
        }
        lowestWater = Float.isFinite(lowest) ? lowest : NO_WATER;
        highestWater = Float.isFinite(highest) ? highest : NO_WATER;
    }

    static float surfaceAt(Level level, BlockPos.MutableBlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        if (!fluid.is(FluidTags.WATER)) return NO_WATER;
        int y = pos.getY();
        if (level.getFluidState(pos.setY(y + 1)).is(FluidTags.WATER)) {
            pos.setY(y);
            return NO_WATER;
        }
        pos.setY(y);
        return y + fluid.getHeight(level, pos);
    }

    public static void upload(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (uploaded || texture == null || mc.level == null || mc.player == null) return;
        uploaded = true;
        NativeImage pixels = texture.getPixels();
        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 eye = Projector.cameraPos();
        boolean water = needsWaterMap();
        if (water) refreshWater(mc.level, mc.player.tickCount, camera.position());
        else waterLevel = null;

        dev.gfx.world.Projector.levelMatrix(camera, MATRIX);
        MATRIX.invert(INVERSE);
        if (!hasPrevious) {
            PREVIOUS.set(MATRIX);
            previousCamera = eye;
            hasPrevious = true;
        }
        INVERSE.get(COLUMN);
        for (int i = 0; i < 16; i++) put(pixels, i, COLUMN[i]);
        MATRIX.get(COLUMN);
        for (int i = 0; i < 16; i++) put(pixels, 16 + i, COLUMN[i]);
        PREVIOUS.get(COLUMN);
        for (int i = 0; i < 16; i++) put(pixels, 32 + i, COLUMN[i]);
        Vec3 moved = eye.subtract(previousCamera);
        if (moved.lengthSqr() > 16 * 16) moved = Vec3.ZERO;
        put(pixels, 48, (float) moved.x);
        put(pixels, 49, (float) moved.y);
        put(pixels, 50, (float) moved.z);
        PREVIOUS.set(MATRIX);
        previousCamera = eye;

        long now = System.nanoTime();
        double seconds = lastUpload == 0 ? 0.016 : Math.min(0.2, (now - lastUpload) / 1.0e9);
        lastUpload = now;
        speed += (moved.length() / Math.max(seconds, 1.0e-3) - speed) * 0.2;

        put(pixels, 51, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0);
        put(pixels, 52, (float) ((System.currentTimeMillis() % 3_600_000L) / 1000.0));
        float sunAngle = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, partialTicks) * (float) (Math.PI / 180.0);
        float moonAngle = camera.attributeProbe().getValue(EnvironmentAttributes.MOON_ANGLE, partialTicks) * (float) (Math.PI / 180.0);
        float starAngle = camera.attributeProbe().getValue(EnvironmentAttributes.STAR_ANGLE, partialTicks) * (float) (Math.PI / 180.0);
        float starBrightness = camera.attributeProbe().getValue(EnvironmentAttributes.STAR_BRIGHTNESS, partialTicks);
        Vector3f sun = new Matrix4f().rotateY((float) Math.toRadians(-90)).rotateX(sunAngle).transformDirection(new Vector3f(0, 1, 0));
        Vector3f moon = new Matrix4f().rotateY((float) Math.toRadians(-90)).rotateX(moonAngle).transformDirection(new Vector3f(0, 1, 0));
        put(pixels, 53, sun.x);
        put(pixels, 54, sun.y);
        put(pixels, 55, sun.z);
        put(pixels, 56, moon.x);
        put(pixels, 57, moon.y);
        put(pixels, 58, moon.z);
        float night = Math.clamp(Math.max(starBrightness * 2f, (0.1f - sun.y) * 4f), 0, 1);
        put(pixels, 59, night);
        put(pixels, 60, mc.level.getRainLevel(partialTicks));
        put(pixels, 61, camera.getFluidInCamera() == net.minecraft.world.level.material.FogType.WATER ? 1 : 0);
        put(pixels, 62, (float) (eye.x % 512.0));
        put(pixels, 63, (float) eye.y);
        put(pixels, 64, (float) (eye.z % 512.0));
        put(pixels, 65, (float) (waterOriginX - eye.x));
        put(pixels, 66, 0);
        put(pixels, 67, (float) (waterOriginZ - eye.z));
        put(pixels, 68, (float) speed);
        BlockPos at = BlockPos.containing(eye);
        put(pixels, 69, mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at) / 15f);
        Vector3f fog = new Vector3f(camera.attributeProbe().getValue(EnvironmentAttributes.FOG_COLOR, partialTicks));
        put(pixels, 70, fog.x);
        put(pixels, 71, fog.y);
        put(pixels, 72, fog.z);
        put(pixels, 73, mc.options.getEffectiveRenderDistance() * 16);
        int dimension = mc.level.dimension() == Level.NETHER ? 1 : mc.level.dimension() == Level.END ? 2 : 0;
        put(pixels, 74, dimension);
        Vector3f sky = new Vector3f(camera.attributeProbe().getValue(EnvironmentAttributes.SKY_COLOR, partialTicks));
        put(pixels, 75, sky.x);
        put(pixels, 76, sky.y);
        put(pixels, 77, sky.z);
        CELESTIAL.identity().rotateY((float) Math.toRadians(-90)).rotateX(starAngle).invert();
        CELESTIAL.get(COLUMN);
        for (int i = 0; i < 16; i++) put(pixels, 78 + i, COLUMN[i]);
        put(pixels, 94, starBrightness);
        put(pixels, 96, mc.options.getCameraType().isFirstPerson() ? 1 : 0);
        put(pixels, 97, !water || lowestWater == NO_WATER ? NO_WATER : (float) (lowestWater - eye.y));
        put(pixels, 98, !water || highestWater == NO_WATER ? NO_WATER : (float) (highestWater - eye.y));
        put(pixels, 99, SkyShader.replacesSky() ? 1 : 0);
        // World rays at three viewport corners. Their differences span the screen.
        putRay(pixels, 100, Projector.worldRay(INVERSE, -1, -1));
        putRay(pixels, 103, Projector.worldRay(INVERSE,  1, -1));
        putRay(pixels, 106, Projector.worldRay(INVERSE, -1,  1));
        SeasonGrade.writeWorldParams(pixels, eye);

        for (int i = 0; i < SLOT_DATA.length; i++) put(pixels, 128 + i, SLOT_DATA[i]);
        if (water && encodedWaterEyeY != eye.y) {
            for (int i = 0; i < WATER.length; i++) {
                put(pixels, 512 + i, WATER[i] == NO_WATER ? NO_WATER : (float) (WATER[i] - eye.y));
            }
            encodedWaterEyeY = eye.y;
        }
        texture.upload();
    }

    private static void putRay(NativeImage pixels, int index, Vector3f ray) {
        put(pixels, index, ray.x);
        put(pixels, index + 1, ray.y);
        put(pixels, index + 2, ray.z);
    }

    private static void put(NativeImage pixels, int index, float value) {
        pixels.setPixel(index % WIDTH, index / WIDTH, Float.floatToRawIntBits(value));
    }
}
