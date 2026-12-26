package dev.features.visuals;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.mixin.gui.BossHealthOverlayAccessor;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Ported from Britva: detects FunTime/SpookyTime traps and platforms from their block update patterns. */
public class StructureInfo extends Module {
    private static final Set<Block> STRUCTURE_BLOCKS = new HashSet<>();

    static {
        for (TrapType type : TrapType.values()) STRUCTURE_BLOCKS.addAll(type.blocks);
        for (PlatformType type : PlatformType.values()) {
            STRUCTURE_BLOCKS.addAll(type.blocks);
            STRUCTURE_BLOCKS.addAll(type.optionalBlocks);
        }
    }

    private final BooleanSetting labels = add(new BooleanSetting("Structure Labels", "Label with the remaining time over every trap and platform", true));
    private final BooleanSetting insideHud = add(new BooleanSetting("Timer Inside", "Timer at the top of the screen while you are inside a structure", true));
    private final BooleanSetting boxes = add(new BooleanSetting("Structure Outline", "Outline around the structure", false));

    private final ConcurrentHashMap<BlockPos, Block> pendingBlocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<BlockPos, DetectedStructure> detectedStructures = new ConcurrentHashMap<>();
    private ClientLevel observedLevel;

    public StructureInfo() {
        super("StructureInfo", "Detects FunTime/SpookyTime traps and platforms", Category.RENDER);
        alias("трапка", "пласт", "структуры", "structure", "trap", "platform");
    }

    @Override
    protected void onEnable() {
        pendingBlocks.clear();
        detectedStructures.clear();
        observedLevel = Minecraft.getInstance().level;
    }

    @Override
    protected void onDisable() {
        pendingBlocks.clear();
        detectedStructures.clear();
        observedLevel = null;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundBlockUpdatePacket update) {
            capture(update.getPos(), update.getBlockState().getBlock());
        } else if (event.packet instanceof ClientboundSectionBlocksUpdatePacket update) {
            update.runUpdates((position, state) -> capture(position, state.getBlock()));
        }
    }

    private void capture(BlockPos position, Block block) {
        if (STRUCTURE_BLOCKS.contains(block)) pendingBlocks.put(position.immutable(), block);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        detectedStructures.entrySet().removeIf(e -> now - e.getValue().createdAtMillis > e.getValue().durationMillis);
        if (mc.level == null || mc.player == null) {
            pendingBlocks.clear();
            detectedStructures.clear();
            observedLevel = null;
            return;
        }
        if (observedLevel != mc.level) {
            observedLevel = mc.level;
            pendingBlocks.clear();
            detectedStructures.clear();
            return;
        }
        if (pendingBlocks.size() < 2) {
            pendingBlocks.clear();
            return;
        }
        Set<Block> observedBlocks = new HashSet<>(pendingBlocks.values());
        TrapType trap = findTrap(observedBlocks);
        PlatformType platform = trap == null ? findPlatform(observedBlocks) : null;
        if (trap != null || platform != null) {
            AABB bounds = boundsOf(pendingBlocks.keySet());
            BlockPos center = BlockPos.containing(bounds.getCenter());
            long duration = trap != null ? trap.durationMillis : platformDuration(platform, bounds);
            String name = trap != null ? trap.displayName : platform.displayName;
            boolean isTrap = trap != null;
            detectedStructures.compute(center, (key, previous) -> previous != null
                && previous.name.equals(name) && previous.bounds.equals(bounds) ? previous
                : new DetectedStructure(name, bounds, now, duration, isTrap));
        }
        pendingBlocks.clear();
    }

    private static TrapType findTrap(Set<Block> blocks) {
        for (TrapType type : TrapType.values()) if (type.blocks.equals(blocks)) return type;
        return null;
    }

    private static PlatformType findPlatform(Set<Block> blocks) {
        for (PlatformType type : PlatformType.values()) {
            if (type.blocks.equals(blocks)) return type;
            if (!type.optionalBlocks.isEmpty()) {
                Set<Block> combined = new HashSet<>(type.blocks);
                combined.addAll(type.optionalBlocks);
                if (combined.equals(blocks)) return type;
            }
        }
        return null;
    }

    private static long platformDuration(PlatformType type, AABB bounds) {
        var server = Minecraft.getInstance().getCurrentServer();
        boolean spooky = server != null && server.ip.toLowerCase().contains("spooky");
        return type == PlatformType.DRAGON && spooky ? 20_000L : bounds.getYsize() <= 2.0 ? 60_000L : 20_000L;
    }

    private static AABB boundsOf(Set<BlockPos> positions) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : positions) {
            minX = Math.min(minX, pos.getX()); minY = Math.min(minY, pos.getY()); minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX() + 1); maxY = Math.max(maxY, pos.getY() + 1); maxZ = Math.max(maxZ, pos.getZ() + 1);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private boolean ready(Minecraft mc) {
        return mc.level != null && mc.level == observedLevel && mc.player != null;
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc) || !boxes.isEnabled() || detectedStructures.isEmpty()) return;
        World3D.Mesh mesh = event.world.mesh(World3D.Layer.GLOW_XRAY);
        Vec3 camera = event.world.camera();
        long now = System.currentTimeMillis();
        for (DetectedStructure s : detectedStructures.values()) {
            if (s.bounds.getCenter().distanceToSqr(mc.player.position()) > 10_000.0) continue;
            float life = Math.max(0.15F, 1.0F - (float) (now - s.createdAtMillis) / s.durationMillis);
            int color = Color.withAlpha(s.trap ? 0xFFFF579A : 0xFF8D7CFF, Math.round(255 * life));
            AABB b = s.bounds;
            Vec3[] p = {
                new Vec3(b.minX, b.minY, b.minZ), new Vec3(b.maxX, b.minY, b.minZ), new Vec3(b.maxX, b.minY, b.maxZ), new Vec3(b.minX, b.minY, b.maxZ),
                new Vec3(b.minX, b.maxY, b.minZ), new Vec3(b.maxX, b.maxY, b.minZ), new Vec3(b.maxX, b.maxY, b.maxZ), new Vec3(b.minX, b.maxY, b.maxZ) };
            int[][] edges = { {0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7} };
            for (int[] edge : edges) JapanFx.streak(mesh, camera, p[edge[0]], p[edge[1]], 0.025, color, color);
        }
        mesh.submit();
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc) || mc.gui.hud.isHidden() || detectedStructures.isEmpty() || (!labels.isEnabled() && !insideHud.isEnabled())) return;
        Renderer2D r = event.renderer;
        float insideY = 14F;
        int bossBars = 0;
        try {
            bossBars = ((BossHealthOverlayAccessor) mc.gui.hud.getBossOverlay()).ruhtles$events().size();
        } catch (RuntimeException ignored) {
        }
        int visibleBossBars = Math.min(bossBars, Math.max(1, (int) Math.ceil((mc.getWindow().getGuiScaledHeight() / 3F - 12F) / 19F)));
        if (visibleBossBars > 0) insideY = Math.max(insideY, 16F + 19F * visibleBossBars);
        long now = System.currentTimeMillis();
        var ordered = detectedStructures.values().stream()
            .sorted(Comparator.comparingLong(DetectedStructure::createdAtMillis).thenComparing(DetectedStructure::name)).toList();
        for (DetectedStructure s : ordered) {
            long remaining = Math.max(0L, s.durationMillis - (now - s.createdAtMillis));
            if (remaining == 0L || s.bounds.getCenter().distanceToSqr(mc.player.position()) > 10_000D) continue;
            float fade = Math.max(0F, Math.min(1F, Math.min((now - s.createdAtMillis) / 220F, remaining / 220F)));
            r.pushAlpha(fade * fade * (3F - 2F * fade));
            try {
                if (contains(mc, s.bounds)) {
                    if (!insideHud.isEnabled()) continue;
                    panel(r, s, r.width() / 2F, insideY, remaining, 1F);
                    insideY += 19F;
                } else if (labels.isEnabled()) {
                    Vec3 at = new Vec3(s.bounds.getCenter().x, s.bounds.maxY + 0.4D, s.bounds.getCenter().z);
                    float[] screen = Projector.toScreen(at);
                    if (screen == null) continue;
                    float distance = (float) at.distanceTo(mc.gameRenderer.mainCamera().position());
                    float distanceScale = Math.max(0.3F, 1F - distance * 0.008F) * Math.max(0.7F, 1F - distance * 0.005F);
                    panel(r, s, screen[0], screen[1] - 7.5F * distanceScale, remaining, distanceScale);
                }
            } finally {
                r.popAlpha();
            }
        }
    }

    private static boolean contains(Minecraft mc, AABB b) {
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        return x >= b.minX && x < b.maxX && z >= b.minZ && z < b.maxZ && y >= b.minY - 1D && y < b.maxY + 1D;
    }

    private static void panel(Renderer2D r, DetectedStructure s, float centerX, float top, long remaining, float scale) {
        String time = remaining >= 60_000L ? remaining / 60_000L + "мин" : (remaining + 999L) / 1000L + "с";
        float size = 9;
        float nameWidth = Theme.MEDIUM.width(s.name, size);
        float timeWidth = Theme.MEDIUM.width(time, size);
        float width = 26F + nameWidth + timeWidth;
        float height = 15F;
        r.push();
        r.translate(centerX, top);
        r.scale(scale, scale);
        float left = -width / 2F;
        float mid = height / 2F;
        int accent = s.trap ? 0xFFFF579A : 0xFF8D7CFF;
        r.rect(left, 0, width, height, 5, 0xE6101012);
        r.circle(left + 9, mid, 3f, accent);
        r.text(Theme.MEDIUM, s.name, left + 17, Theme.textY(Theme.MEDIUM, size, mid), size, 0xFFF3F3F3);
        r.text(Theme.MEDIUM, time, left + width - timeWidth - 5, Theme.textY(Theme.MEDIUM, size, mid), size, 0xFFBFC3CB);
        r.pop();
    }

    private record DetectedStructure(String name, AABB bounds, long createdAtMillis, long durationMillis, boolean trap) {}

    private enum PlatformType {
        DEFAULT("Обычный", set(Blocks.ANDESITE, Blocks.COBBLESTONE, Blocks.DEAD_TUBE_CORAL_BLOCK), Set.of()),
        DRAGON("Драконий", set(Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.LODESTONE, Blocks.POLISHED_BASALT, Blocks.POLISHED_BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SMOOTH_STONE), set(Blocks.NETHERITE_BLOCK)),
        PEARL("Жемчужный", set(Blocks.DARK_PRISMARINE, Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS), Set.of()),
        MYSTIC("Мистический", set(Blocks.END_STONE_BRICKS, Blocks.STAINED_GLASS.purple(), Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR), Set.of()),
        GHOST("Призрачный", set(Blocks.CHISELED_QUARTZ_BLOCK, Blocks.QUARTZ_PILLAR, Blocks.SMOOTH_QUARTZ, Blocks.STAINED_GLASS.white()), Set.of()),
        NIGHTMARISH("Кошмарный", set(Blocks.BLACKSTONE, Blocks.BONE_BLOCK, Blocks.POLISHED_BASALT), Set.of()),
        SPOOKY("Зловещий", set(Blocks.INFESTED_CRACKED_STONE_BRICKS, Blocks.INFESTED_MOSSY_STONE_BRICKS, Blocks.INFESTED_STONE_BRICKS, Blocks.LODESTONE), set(Blocks.INFESTED_CHISELED_STONE_BRICKS)),
        LETHAL("Смертельный", set(Blocks.CHISELED_NETHER_BRICKS, Blocks.MAGMA_BLOCK, Blocks.NETHER_BRICKS, Blocks.RED_NETHER_BRICKS), Set.of()),
        CRUEL("Жестокий", set(Blocks.BLACKSTONE, Blocks.CRYING_OBSIDIAN, Blocks.GILDED_BLACKSTONE, Blocks.NETHERITE_BLOCK, Blocks.POLISHED_BLACKSTONE_BRICKS), Set.of()),
        ICY("Ледяной", set(Blocks.ICE, Blocks.PACKED_ICE, Blocks.SNOW_BLOCK), Set.of()),
        INSIDIOUS("Коварный", set(Blocks.CHISELED_NETHER_BRICKS, Blocks.NETHER_BRICKS, Blocks.NETHER_WART_BLOCK, Blocks.RED_NETHER_BRICKS), Set.of()),
        CURSED("Проклятый", set(Blocks.BLACKSTONE, Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.CRYING_OBSIDIAN, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.RESPAWN_ANCHOR), Set.of()),
        EXCRUCIATING("Мучительный", set(Blocks.BLACKSTONE, Blocks.COAL_BLOCK, Blocks.NETHERITE_BLOCK, Blocks.POLISHED_BLACKSTONE_BRICKS), Set.of()),
        ROYAL("Царский", set(Blocks.DIORITE, Blocks.STAINED_GLASS.lightGray(), Blocks.NETHERITE_BLOCK, Blocks.POLISHED_DIORITE), set(Blocks.GILDED_BLACKSTONE)),
        SINGULAR("Сингулярный", set(Blocks.CONCRETE.black(), Blocks.COAL_BLOCK), Set.of()),
        UNVOIDABLE("Неизбежный", set(Blocks.ANDESITE, Blocks.DEAD_TUBE_CORAL_BLOCK, Blocks.POLISHED_BASALT), Set.of());

        final String displayName;
        final Set<Block> blocks;
        final Set<Block> optionalBlocks;

        PlatformType(String n, Set<Block> b, Set<Block> o) {
            displayName = n + " пласт";
            blocks = b;
            optionalBlocks = o;
        }
    }

    private enum TrapType {
        DEFAULT("Обычная", 15000, set(Blocks.ANDESITE, Blocks.ANDESITE_STAIRS, Blocks.COBBLESTONE, Blocks.DEAD_TUBE_CORAL_BLOCK)),
        DRAGON("Драконья", 30000, set(Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.LODESTONE, Blocks.NETHERITE_BLOCK, Blocks.POLISHED_BASALT, Blocks.POLISHED_BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.RESPAWN_ANCHOR, Blocks.SMOOTH_STONE_SLAB)),
        PEARL("Жемчужная", 15000, set(Blocks.DARK_PRISMARINE, Blocks.DARK_PRISMARINE_SLAB, Blocks.DARK_PRISMARINE_STAIRS, Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.SEA_LANTERN)),
        MYSTIC("Мистическая", 15000, set(Blocks.END_STONE, Blocks.END_STONE_BRICK_WALL, Blocks.END_STONE_BRICKS, Blocks.STAINED_GLASS.purple(), Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR, Blocks.PURPUR_STAIRS)),
        GHOST("Призрачная", 15000, set(Blocks.CHISELED_QUARTZ_BLOCK, Blocks.DIORITE, Blocks.QUARTZ_PILLAR, Blocks.QUARTZ_STAIRS, Blocks.SEA_LANTERN, Blocks.SMOOTH_QUARTZ_SLAB, Blocks.STAINED_GLASS.white())),
        NIGHTMARISH("Кошмарная", 15000, set(Blocks.BLACKSTONE, Blocks.BLACKSTONE_SLAB, Blocks.BONE_BLOCK, Blocks.CHISELED_QUARTZ_BLOCK, Blocks.POLISHED_BASALT)),
        SPOOKY("Зловещая", 15000, set(Blocks.INFESTED_CHISELED_STONE_BRICKS, Blocks.INFESTED_CRACKED_STONE_BRICKS, Blocks.INFESTED_MOSSY_STONE_BRICKS, Blocks.INFESTED_STONE_BRICKS, Blocks.LODESTONE, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_WALL)),
        LETHAL("Смертельная", 15000, set(Blocks.CHISELED_NETHER_BRICKS, Blocks.MAGMA_BLOCK, Blocks.NETHER_BRICKS, Blocks.RED_NETHER_BRICK_STAIRS, Blocks.RED_NETHER_BRICK_WALL, Blocks.RED_NETHER_BRICKS)),
        CRUEL("Жестокая", 15000, set(Blocks.BLACKSTONE, Blocks.BLACKSTONE_SLAB, Blocks.CRYING_OBSIDIAN, Blocks.GILDED_BLACKSTONE, Blocks.NETHERITE_BLOCK, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB, Blocks.POLISHED_BLACKSTONE_BRICKS)),
        ICY("Ледяная", 15000, set(Blocks.ICE, Blocks.PACKED_ICE, Blocks.SNOW, Blocks.SNOW_BLOCK, Blocks.CONCRETE.white())),
        INSIDIOUS("Коварная", 15000, set(Blocks.CHISELED_NETHER_BRICKS, Blocks.NETHER_BRICK_SLAB, Blocks.NETHER_BRICK_STAIRS, Blocks.NETHER_BRICKS, Blocks.NETHER_WART_BLOCK, Blocks.RED_NETHER_BRICK_STAIRS, Blocks.RED_NETHER_BRICKS)),
        CURSED("Проклятая", 15000, set(Blocks.BLACKSTONE, Blocks.BLACKSTONE_SLAB, Blocks.BLACKSTONE_STAIRS, Blocks.CHISELED_POLISHED_BLACKSTONE, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.CRYING_OBSIDIAN, Blocks.NETHERITE_BLOCK, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.RESPAWN_ANCHOR)),
        EXCRUCIATING("Мучительная", 15000, set(Blocks.CONCRETE.black(), Blocks.BLACKSTONE, Blocks.BLACKSTONE_STAIRS, Blocks.COAL_BLOCK, Blocks.NETHERITE_BLOCK, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB, Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.POLISHED_BLACKSTONE_WALL)),
        ROYAL("Царская", 15000, set(Blocks.DIORITE, Blocks.DIORITE_STAIRS, Blocks.DIORITE_WALL, Blocks.GILDED_BLACKSTONE, Blocks.STAINED_GLASS.lightGray(), Blocks.NETHERITE_BLOCK, Blocks.POLISHED_DIORITE, Blocks.POLISHED_DIORITE_SLAB)),
        SINGULAR("Сингулярная", 15000, set(Blocks.CONCRETE.black(), Blocks.BLACKSTONE_SLAB, Blocks.COAL_BLOCK)),
        UNVOIDABLE("Неизбежная", 15000, set(Blocks.ANDESITE, Blocks.ANDESITE_STAIRS, Blocks.DEAD_TUBE_CORAL_BLOCK, Blocks.POLISHED_BASALT));

        final String displayName;
        final long durationMillis;
        final Set<Block> blocks;

        TrapType(String n, long d, Set<Block> b) {
            displayName = n + " трапка";
            durationMillis = d;
            blocks = b;
        }
    }

    private static Set<Block> set(Block... blocks) {
        return Set.of(blocks);
    }
}
