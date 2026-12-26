package dev.features.visuals.world;

import com.mojang.blaze3d.platform.NativeImage;
import dev.boot.Ruhtles;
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
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class GlassVapor extends Module {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "glass_vapor");
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/glass_vapor_params.png");
    private static final int WIDTH = 16;
    private static final int MAX_DROPS = 96;
    private static final float RADIUS_SCALE = 1.85f;

    private final NumberSetting density = add(new NumberSetting("Density", "How close the drops are to each other", 5, 1, 12, 1));
    private final NumberSetting spawnRate = add(new NumberSetting("Drops Per Second", "", 14, 4, 30, 1));
    private final NumberSetting blobSize = add(new NumberSetting("Size", "", 0.3, 0.15, 0.55, 0.01));
    private final NumberSetting riseHeight = add(new NumberSetting("Rise Height", "How high the drops rise", 1.6, 0.6, 3, 0.1));
    private final NumberSetting lifetime = add(new NumberSetting("Lifetime", "How long a drop rises, in milliseconds", 1600, 900, 3000, 50));
    private final NumberSetting distort = add(new NumberSetting("Distortion", "How much the glass bends the world", 1, 0.2, 3, 0.1));
    private final NumberSetting ripple = add(new NumberSetting("Ripple", "Small waves over the glass", 1, 0, 3, 0.1));
    private final NumberSetting rim = add(new NumberSetting("Rim", "A bright edge around the glass", 0.7, 0, 1.5, 0.05));
    private final NumberSetting chroma = add(new NumberSetting("Chroma", "Colors split through the glass", 0.35, 0, 1, 0.05));
    private final ModeSetting style = add(new ModeSetting("Style", "Japanese palettes, one color, two flowing colors or a rainbow", "Russia", ColorFx.STYLES));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0xFFA0DCFF).visibleWhen(() -> style.is("Static") || style.is("Gradient")));
    private final ColorSetting color2 = add(new ColorSetting("Color 2", "", 0xFFFFB0CB).visibleWhen(() -> style.is("Gradient")));
    private final ColorSetting tint = add(new ColorSetting("Tint", "Mixed into every drop", 0xFFA0DCFF));
    private final NumberSetting tintStrength = add(new NumberSetting("Tint Strength", "", 45, 0, 100, 1));
    private final BooleanSetting depthGate = add(new BooleanSetting("Hide Behind Walls", "Walls in front of a drop hide it", true));

    private static volatile @Nullable Identifier active;
    private final List<Drop> drops = new ArrayList<>();
    private final float[] data = new float[WIDTH * (MAX_DROPS + 1)];
    private final Matrix4f viewProj = new Matrix4f();
    private final Vector4f centerClip = new Vector4f();
    private final Vector4f axisClip = new Vector4f();
    private final long start = System.currentTimeMillis();
    private @Nullable DynamicTexture params;
    private @Nullable Vec3 lastPos;
    private @Nullable Vec3 lastSpawnPos;
    private long nextBurstMs;
    private long seq;
    private float centerU;
    private float centerV;
    private float centerDist;
    private float axisV;

    public GlassVapor() {
        super("GlassVapor", "Drops of glass vapor rise behind you as you walk", Category.RENDER);
    }

    public static @Nullable Identifier activeEffect() {
        return active;
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    private void reset() {
        drops.clear();
        lastPos = null;
        lastSpawnPos = null;
        nextBurstMs = 0;
        seq = 0;
        active = null;
    }

    @EventHandler
    private void onWorldRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        long now = System.currentTimeMillis();
        Vec3 playerPos = mc.player.getPosition(event.partialTicks);
        boolean moving = false;
        if (lastPos != null) {
            double dx = playerPos.x - lastPos.x;
            double dz = playerPos.z - lastPos.z;
            moving = mc.player.onGround() && dx * dx + dz * dz > 1.0e-6;
        }
        if (moving) spawnDrop(playerPos, now);
        lastPos = playerPos;
        drops.removeIf(drop -> now - drop.spawnMs >= drop.delayMs + drop.burstMs + drop.riseMs);

        active = pack(mc, now) ? EFFECT : null;
    }

    private void spawnDrop(Vec3 pos, long now) {
        float spacing = Mth.clamp(1.5f / Math.max(1, density.getFloat()), 0.1f, 1.5f);
        if (lastSpawnPos != null && lastSpawnPos.distanceToSqr(pos) < spacing * spacing) return;
        lastSpawnPos = pos;

        long seed = seq++;
        long minStep = (long) (1000 / Math.max(1, spawnRate.getFloat()));
        long burstAt = Math.max(now + (long) (40 + 160 * hash(seed + 2)), nextBurstMs);
        if (burstAt - now > 350) return;
        nextBurstMs = burstAt + (long) (minStep * (0.85f + 0.3f * hash(seed + 11)));

        Drop drop = new Drop();
        drop.x = pos.x + (hash(seed) - 0.5f) * 0.9f;
        drop.y = pos.y + 0.02;
        drop.z = pos.z + (hash(seed + 1) - 0.5f) * 0.9f;
        drop.spawnMs = now;
        drop.delayMs = burstAt - now;
        drop.burstMs = 320 * (0.8f + 0.4f * hash(seed + 3));
        drop.riseMs = lifetime.getFloat() * (0.85f + 0.3f * hash(seed + 4));
        drop.dropR = blobSize.getFloat() * (0.75f + 0.5f * hash(seed + 6));
        drop.colorPos = (seed * 30 % 360) / 360f;
        drop.riseMul = 0.85f + hash(seed + 7) * 0.35f;
        drop.wobAmp = 0.1f + hash(seed + 8) * 0.12f;
        drop.wobSpeed = 1.6f + hash(seed + 9) * 1.8f;
        drop.phase = hash(seed + 10) * (float) (Math.PI * 2);
        drops.add(drop);
        while (drops.size() > MAX_DROPS) drops.removeFirst();
    }

    private boolean pack(Minecraft mc, long now) {
        if (drops.isEmpty()) return false;
        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 cam = dev.gfx.world.Projector.cameraPos();
        dev.gfx.world.Projector.levelMatrix(camera, viewProj);
        float far = Math.max(192, (mc.options.getEffectiveRenderDistance() + 1) * 16f);
        float riseH = riseHeight.getFloat();
        float time = (now - start) / 1000f;
        java.util.Arrays.fill(data, 0);

        int count = 0;
        for (int i = drops.size() - 1; i >= 0 && count < MAX_DROPS; i--) {
            Drop drop = drops.get(i);
            float age = now - drop.spawnMs;
            if (age < drop.delayMs) continue;

            float rx, ry, h, env, wobbleT;
            if (age < drop.delayMs + drop.burstMs) {
                float b = smooth((age - drop.delayMs) / drop.burstMs);
                rx = drop.dropR * b;
                ry = rx * (0.55f + 0.3f * b);
                h = ry * 0.55f;
                env = smooth(Math.min(b * 2, 1));
                wobbleT = 0.15f * b;
            } else {
                float r = (age - drop.delayMs - drop.burstMs) / drop.riseMs;
                rx = drop.dropR * (1 - 0.45f * r);
                float stretch = (float) Math.sin(Math.PI * smooth(Math.min(r * 1.2f, 1)));
                ry = rx * (0.85f + 1.15f * stretch);
                h = drop.dropR * 0.85f * 0.55f + riseH * drop.riseMul * (float) Math.pow(r, 1.3);
                env = 1 - smooth(Mth.clamp((r - 0.72f) / 0.28f, 0, 1));
                wobbleT = 0.15f + 0.85f * r;
            }
            if (env <= 0.01f || rx <= 0.01f) continue;

            float wobT = now * 0.001f;
            float wx = (float) (Math.sin(wobT * drop.wobSpeed + drop.phase) * drop.wobAmp * wobbleT);
            float wz = (float) (Math.cos(wobT * drop.wobSpeed * 0.83f + drop.phase * 1.7f) * drop.wobAmp * wobbleT);
            float rxS = rx * RADIUS_SCALE;
            float ryS = ry * RADIUS_SCALE;
            int rgb = Color.lerp(ColorFx.color(style, color, color2, drop.colorPos, time), Color.withAlpha(tint.getColor(), 255), 0.35f);
            count = packEllipsoid(count, cam, drop.x + wx, drop.y + h, drop.z + wz, rxS, ryS, rxS, env,
                Math.max(rxS, ryS) * 0.55f, rgb, drop.phase, far);
        }
        if (count == 0) return false;

        float[] depth = depthCoefficients(camera);
        data[0] = count;
        data[1] = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        data[2] = time % 1000;
        data[3] = 0.016f * distort.getFloat();
        data[4] = rim.getFloat();
        data[5] = Mth.clamp(tintStrength.getFloat() / 100, 0, 1);
        data[6] = 0.008f * ripple.getFloat();
        data[7] = depthGate.isEnabled() ? 1 : 0;
        data[8] = depth[0];
        data[9] = depth[1];
        data[10] = chroma.getFloat() * 0.6f;
        data[11] = far;
        upload(mc);
        return true;
    }

    private float[] depthCoefficients(Camera camera) {
        Vector3fc forward = camera.forwardVector();
        float w1 = 1, w2 = 64;
        float n1 = ndcDepth(forward, w1);
        float n2 = ndcDepth(forward, w2);
        boolean zeroToOne = n1 >= -1.0e-3f && n2 >= -1.0e-3f;
        float d1 = zeroToOne ? n1 : n1 * 0.5f + 0.5f;
        float d2 = zeroToOne ? n2 : n2 * 0.5f + 0.5f;
        float b = (d1 - d2) / (1 / w1 - 1 / w2);
        return new float[] { d1 - b / w1, b };
    }

    private float ndcDepth(Vector3fc forward, float distance) {
        Vector4f point = new Vector4f(forward.x() * distance, forward.y() * distance, forward.z() * distance, 1);
        viewProj.transform(point);
        return point.z / point.w;
    }

    private int packEllipsoid(int count, Vec3 cam, double wx, double wy, double wz, float ax, float ay, float az, float envIn,
                              float halfExtent, int rgb, float phase, float far) {
        float relX = (float) (wx - cam.x);
        float relY = (float) (wy - cam.y);
        float relZ = (float) (wz - cam.z);
        float env = envIn * nearFade(relX, relY, relZ, halfExtent);
        if (env <= 0.01f || !projectCenter(relX, relY, relZ, far)) return count;

        float cu = centerU;
        float cv = centerV;
        float dist = centerDist;
        float e1x = axisU(ax, 0, 0);
        float e1y = axisV;
        float e2x = axisU(0, ay, 0);
        float e2y = axisV;
        float e3x = axisU(0, 0, az);
        float e3y = axisV;
        float bxx = e1x * e1x + e2x * e2x + e3x * e3x;
        float bxy = e1x * e1y + e2x * e2y + e3x * e3y;
        float byy = e1y * e1y + e2y * e2y + e3y * e3y;
        float mid = 0.5f * (bxx + byy);
        float disc = (float) Math.sqrt(0.25f * (bxx - byy) * (bxx - byy) + bxy * bxy);
        float l1sq = mid + disc;
        float l2sq = Math.max(mid - disc, 1.0e-12f);
        float l1 = (float) Math.sqrt(l1sq);
        float l2 = (float) Math.sqrt(l2sq);
        if (l1 < 1.0e-5f || l2 < 1.0e-5f) return count;
        env *= sizeFade(l1, l2);
        if (env <= 0.01f || !onScreen(cu, cv, l1, l2)) return count;

        float vx, vy;
        if (Math.abs(bxy) > 1.0e-10f) {
            vx = bxy;
            vy = l1sq - bxx;
        } else if (bxx >= byy) {
            vx = 1;
            vy = 0;
        } else {
            vx = 0;
            vy = 1;
        }
        float vl = (float) Math.sqrt(vx * vx + vy * vy);
        if (vl < 1.0e-12f) {
            vx = 1;
            vy = 0;
            vl = 1;
        }
        vx /= vl;
        vy /= vl;

        int base = WIDTH * (count + 1);
        data[base] = cu;
        data[base + 1] = cv;
        data[base + 2] = dist;
        data[base + 3] = env;
        data[base + 4] = vx * l1;
        data[base + 5] = vy * l1;
        data[base + 6] = -vy * l2;
        data[base + 7] = vx * l2;
        data[base + 9] = phase;
        data[base + 10] = 0.1f;
        data[base + 11] = 1;
        data[base + 12] = Color.red(rgb) / 255f;
        data[base + 13] = Color.green(rgb) / 255f;
        data[base + 14] = Color.blue(rgb) / 255f;
        return count + 1;
    }

    private boolean projectCenter(float relX, float relY, float relZ, float far) {
        centerClip.set(relX, relY, relZ, 1);
        viewProj.transform(centerClip);
        if (centerClip.w <= 0.05f || centerClip.w > far) return false;
        float iw = 1 / centerClip.w;
        centerU = centerClip.x * iw * 0.5f + 0.5f;
        centerV = centerClip.y * iw * 0.5f + 0.5f;
        centerDist = centerClip.w;
        return true;
    }

    private float axisU(float ax, float ay, float az) {
        axisClip.set(ax, ay, az, 0);
        viewProj.transform(axisClip);
        float iw2 = 1 / (centerClip.w * centerClip.w);
        float u = 0.5f * (axisClip.x * centerClip.w - centerClip.x * axisClip.w) * iw2;
        axisV = 0.5f * (axisClip.y * centerClip.w - centerClip.y * axisClip.w) * iw2;
        return u;
    }

    private void upload(Minecraft mc) {
        if (params == null) params = new DynamicTexture(() -> "ruhtles glass vapor params", WIDTH, MAX_DROPS + 1, true);
        AbstractTexture registered = mc.getTextureManager().getTexture(PARAMS);
        if (registered != params) mc.getTextureManager().register(PARAMS, params);
        NativeImage pixels = params.getPixels();
        for (int y = 0; y <= MAX_DROPS; y++) {
            for (int x = 0; x < WIDTH; x++) {
                pixels.setPixel(x, y, floatPixel(data[y * WIDTH + x]));
            }
        }
        params.upload();
    }

    private static int floatPixel(float value) {
        int bits = Float.floatToRawIntBits(value);
        int r = bits & 0xFF;
        int g = (bits >>> 8) & 0xFF;
        int b = (bits >>> 16) & 0xFF;
        int a = (bits >>> 24) & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static boolean onScreen(float cu, float cv, float l1, float l2) {
        float ext = (l1 + l2) * 1.5f + 0.05f;
        return cu >= -ext && cu <= 1 + ext && cv >= -ext && cv <= 1 + ext;
    }

    private static float nearFade(float relX, float relY, float relZ, float halfExtent) {
        float dist = (float) Math.sqrt(relX * relX + relY * relY + relZ * relZ) - halfExtent;
        return smooth(Mth.clamp((dist - 0.6f) / 0.75f, 0, 1));
    }

    private static float sizeFade(float l1, float l2) {
        return 1 - smooth(Mth.clamp((Math.max(l1, l2) - 0.5f) / 0.35f, 0, 1));
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float hash(long value) {
        long n = value;
        n = (n ^ n >>> 33) * -336448155523654707L;
        n ^= n >>> 33;
        return (float) (n >>> 8 & 0xFFFFFFL) / 1.6777216E7f;
    }

    private static final class Drop {
        double x, y, z;
        long spawnMs;
        float delayMs;
        float burstMs;
        float riseMs;
        float dropR;
        float colorPos;
        float riseMul;
        float wobAmp;
        float wobSpeed;
        float phase;
    }
}
