package dev.features.visuals.world;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class DynamicLights extends Module {
    private static final Identifier EFFECT = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "dynamic_lights");
    private static final Identifier PARAMS = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "textures/effect/dynamic_lights_params.png");
    private static final int WIDTH = 64;
    private static final int HEIGHT = 7;
    private static final int MAX_LIGHTS = 48;

    private final NumberSetting intensity = add(new NumberSetting("Intensity", "How bright the lights are", 1.2, 0, 3, 0.05));
    private final NumberSetting range = add(new NumberSetting("Range", "How far around you light blocks are found", 20, 8, 32, 1));
    private final NumberSetting reflections = add(new NumberSetting("Reflections", "How glossy surfaces reflect the lights", 0.7, 0, 2, 0.05));
    private final NumberSetting volumetric = add(new NumberSetting("Volumetric", "A glow in the air around the lights", 0.35, 0, 1, 0.05));
    private final BooleanSetting shadows = add(new BooleanSetting("Shadows", "Light goes around blocks and does not leak through walls", true));
    private final NumberSetting quality = add(new NumberSetting("Shadow Quality", "Steps per light, more is cleaner and slower", 6, 3, 12, 1).visibleWhen(shadows::isEnabled));
    private final BooleanSetting blocks = add(new BooleanSetting("Blocks", "Torches, lanterns, lava and other glowing blocks", true));
    private final BooleanSetting held = add(new BooleanSetting("Held Items", "Light items in your hands and in others'", true));
    private final BooleanSetting entities = add(new BooleanSetting("Entities", "Burning mobs, blazes, dropped glowing items", true));
    private final BooleanSetting visuals = add(new BooleanSetting("Visuals", "The glowing visuals of the client give light", true));

    public record Light(Vec3 position, float radius, int color, float strength) {
    }

    private static volatile @Nullable Identifier active;
    private static @Nullable DynamicLights instance;
    private static final List<Light> FRAME = new ArrayList<>();
    private static final int MAX_LANTERN_LIGHTS = 24;
    private static final double LANTERN_LIGHT_RANGE = 48;
    private static int lanternLights;

    private @Nullable DynamicTexture params;
    private List<Light> blockLights = List.of();
    private int scanTicks;
    private final Matrix4f matrix = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    private final float[] column = new float[16];

    public DynamicLights() {
        super("DynamicLights", "Shader lights from torches, items and visuals with shadows and reflections", Category.RENDER);
        instance = this;
    }

    public static @Nullable Identifier activeEffect() {
        return Minecraft.getInstance().level == null ? null : active;
    }

    public static void add(Vec3 position, int color, float radius, float strength) {
        DynamicLights module = instance;
        if (module == null || !module.isEnabled() || !module.visuals.isEnabled() || FRAME.size() > 256) return;
        FRAME.add(new Light(position, radius, color, strength));
    }

    static void addLantern(Vec3 position, int color, float radius, float strength) {
        if (FRAME.size() >= 256 || lanternLights >= MAX_LANTERN_LIGHTS) return;
        Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
        if (position.distanceToSqr(camera) > LANTERN_LIGHT_RANGE * LANTERN_LIGHT_RANGE) return;
        lanternLights++;
        FRAME.add(new Light(position, radius, color, strength));
    }

    public static void finishFrame(float partialTicks) {
        if (instance != null) instance.renderFrame(partialTicks);
    }

    @Override
    protected void onDisable() {
        active = null;
        FRAME.clear();
        blockLights = List.of();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            active = null;
            return;
        }
        if (++scanTicks >= 10) {
            scanTicks = 0;
            blockLights = blocks.isEnabled() ? scanBlocks(mc.level, mc.player.blockPosition(), range.getInt()) : List.of();
        }
    }

    private static List<Light> scanBlocks(ClientLevel level, BlockPos center, int radius) {
        List<Light> found = new ArrayList<>();
        int minY = Math.max(level.getMinY(), center.getY() - radius);
        int maxY = Math.min(level.getMaxY(), center.getY() + radius);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
                    int index = level.getSectionIndexFromSectionY(sy);
                    if (index < 0 || index >= sections.length) continue;
                    LevelChunkSection section = sections[index];
                    if (section.hasOnlyAir() || !section.maybeHas(s -> s.getLightEmission() > 0)) continue;
                    for (int y = 0; y < 16; y++) {
                        int wy = (sy << 4) + y;
                        if (wy < minY || wy > maxY) continue;
                        for (int z = 0; z < 16; z++) {
                            int wz = (cz << 4) + z;
                            if (Math.abs(wz - center.getZ()) > radius) continue;
                            for (int x = 0; x < 16; x++) {
                                int wx = (cx << 4) + x;
                                if (Math.abs(wx - center.getX()) > radius) continue;
                                BlockState state = section.getBlockState(x, y, z);
                                int emission = state.getLightEmission();
                                if (emission <= 0) continue;
                                pos.set(wx, wy, wz);
                                String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
                                double up = name.contains("lava") ? 0.9 : name.contains("torch") ? 0.65 : 0.5;
                                found.add(new Light(new Vec3(wx + 0.5, wy + up, wz + 0.5), 1.5f + emission * 0.55f, blockColor(name), emission / 15f));
                            }
                        }
                    }
                }
            }
        }
        return found;
    }

    static int blockColor(String name) {
        if (name.contains("soul")) return 0x4FD8FF;
        if (name.contains("redstone")) return 0xFF2A1A;
        if (name.contains("sea_lantern") || name.contains("beacon") || name.contains("end_rod") || name.contains("conduit")) return 0xCFEFFF;
        if (name.contains("ochre_froglight")) return 0xFFE2A0;
        if (name.contains("verdant_froglight")) return 0xA8FFB0;
        if (name.contains("pearlescent_froglight")) return 0xFFB8F0;
        if (name.contains("amethyst")) return 0xB070FF;
        if (name.contains("crying_obsidian") || name.contains("respawn_anchor") || name.contains("portal") || name.contains("ender_chest")) return 0x9A3CFF;
        if (name.contains("glow_lichen") || name.contains("cave_vines") || name.contains("glow_berries")) return 0xA8FFCF;
        if (name.contains("sculk")) return 0x2AD8D0;
        if (name.contains("lava") || name.contains("magma")) return 0xFF6A20;
        if (name.contains("candle")) return 0xFFB060;
        if (name.contains("glowstone") || name.contains("shroomlight") || name.contains("lamp") || name.contains("jack_o_lantern")) return 0xFFC66A;
        if (name.contains("torch") || name.contains("lantern") || name.contains("fire") || name.contains("furnace") || name.contains("smoker")) return 0xFF9A3C;
        return 0xFFC07A;
    }

    private static int itemEmission(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Item item = stack.getItem();
        if (item instanceof BlockItem block) return block.getBlock().defaultBlockState().getLightEmission();
        if (item == Items.LAVA_BUCKET) return 15;
        if (item == Items.BLAZE_ROD || item == Items.BLAZE_POWDER || item == Items.FIRE_CHARGE) return 10;
        if (item == Items.GLOWSTONE_DUST || item == Items.GLOW_INK_SAC || item == Items.GLOW_BERRIES) return 8;
        if (item == Items.NETHER_STAR || item == Items.END_CRYSTAL) return 12;
        if (item == Items.SPECTRAL_ARROW || item == Items.MAGMA_CREAM) return 6;
        return 0;
    }

    private static String itemName(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof BlockItem block) return BuiltInRegistries.BLOCK.getKey(block.getBlock()).getPath();
        if (item == Items.LAVA_BUCKET || item == Items.MAGMA_CREAM) return "lava";
        if (item == Items.BLAZE_ROD || item == Items.BLAZE_POWDER || item == Items.FIRE_CHARGE) return "fire";
        if (item == Items.GLOW_INK_SAC || item == Items.GLOW_BERRIES) return "glow_lichen";
        if (item == Items.NETHER_STAR || item == Items.END_CRYSTAL || item == Items.SPECTRAL_ARROW) return "end_rod";
        return "glowstone";
    }

    private void entityLights(Minecraft mc, float partial, List<Light> out) {
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        double reach = range.get() * 1.5;
        for (Entity entity : mc.level.entitiesForRendering()) {
            Vec3 at = entity.getPosition(partial);
            if (at.distanceToSqr(camera) > reach * reach) continue;
            boolean self = entity == mc.player;
            if (held.isEnabled() && entity instanceof LivingEntity living) {
                for (int hand = 0; hand < 2; hand++) {
                    ItemStack stack = hand == 0 ? living.getMainHandItem() : living.getOffhandItem();
                    int emission = itemEmission(stack);
                    if (emission <= 0) continue;
                    double yaw = Math.toRadians(living.getViewYRot(partial));
                    double side = (hand == 0) == (living.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? -0.35 : 0.35;
                    Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
                    Vec3 right = new Vec3(-forward.z, 0, forward.x);
                    Vec3 pos = at.add(0, living.getBbHeight() * (self ? 0.72 : 0.55), 0).add(forward.scale(0.45)).add(right.scale(side));
                    out.add(new Light(pos, 1.5f + emission * 0.55f, blockColor(itemName(stack)), emission / 15f));
                }
            }
            if (!entities.isEnabled() || self) continue;
            Vec3 middle = at.add(0, entity.getBbHeight() * 0.5, 0);
            if (entity instanceof ItemEntity item) {
                int emission = itemEmission(item.getItem());
                if (emission > 0) out.add(new Light(middle.add(0, 0.2, 0), 1 + emission * 0.4f, blockColor(itemName(item.getItem())), emission / 15f * 0.8f));
            } else if (entity instanceof Blaze) {
                out.add(new Light(middle, 8, 0xFF8A2A, 0.9f));
            } else if (entity instanceof MagmaCube) {
                out.add(new Light(middle, 5, 0xFF5A1A, 0.6f));
            } else if (entity.isOnFire()) {
                out.add(new Light(middle, 7, 0xFF8A30, 0.85f));
            }
        }
    }

    private void renderFrame(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        boolean enabled = isEnabled();
        if (mc.level == null || mc.player == null || (!enabled && FRAME.isEmpty())) {
            FRAME.clear();
            lanternLights = 0;
            active = null;
            return;
        }
        if (params == null) params = new DynamicTexture(() -> "ruhtles dynamic lights", WIDTH, HEIGHT, true);
        if (mc.getTextureManager().getTexture(PARAMS) != params) mc.getTextureManager().register(PARAMS, params);
        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 eye = dev.gfx.world.Projector.cameraPos();
        List<Light> lights = new ArrayList<>();
        if (enabled) {
            lights.addAll(blockLights);
            entityLights(mc, partialTicks, lights);
        }
        lights.addAll(FRAME);
        FRAME.clear();
        lanternLights = 0;
        lights.sort(Comparator.comparingDouble(l -> l.position.distanceTo(eye) - l.radius * 0.5));

        NativeImage pixels = params.getPixels();
        dev.gfx.world.Projector.levelMatrix(camera, matrix);
        matrix.invert(inverse);
        inverse.get(column);
        for (int i = 0; i < 16; i++) put(pixels, i, column[i]);
        matrix.get(column);
        for (int i = 0; i < 16; i++) put(pixels, 16 + i, column[i]);
        int count = Math.min(enabled ? MAX_LIGHTS : 8, lights.size());
        put(pixels, 32, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0);
        put(pixels, 33, count);
        put(pixels, 34, enabled ? intensity.getFloat() : 0.9f);
        put(pixels, 35, enabled ? reflections.getFloat() : 0);
        put(pixels, 36, enabled ? (shadows.isEnabled() ? quality.getInt() : 0) : 4);
        put(pixels, 37, enabled ? volumetric.getFloat() : 0);
        put(pixels, 38, (float) ((System.currentTimeMillis() % 100000L) / 1000.0));
        for (int i = 0; i < count; i++) {
            Light light = lights.get(i);
            int base = WIDTH + i * 8;
            put(pixels, base, (float) (light.position.x - eye.x));
            put(pixels, base + 1, (float) (light.position.y - eye.y));
            put(pixels, base + 2, (float) (light.position.z - eye.z));
            put(pixels, base + 3, light.radius);
            put(pixels, base + 4, (light.color >> 16 & 255) / 255f);
            put(pixels, base + 5, (light.color >> 8 & 255) / 255f);
            put(pixels, base + 6, (light.color & 255) / 255f);
            put(pixels, base + 7, light.strength);
        }
        params.upload();
        active = count > 0 ? EFFECT : null;
    }

    private static void put(NativeImage pixels, int index, float value) {
        pixels.setPixel(index % WIDTH, index / WIDTH, Float.floatToRawIntBits(value));
    }
}
