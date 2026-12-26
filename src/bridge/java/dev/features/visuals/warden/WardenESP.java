package dev.features.visuals.warden;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.JapanFx;
import dev.gfx.world.Projector;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ported from Britva: timers and colored boxes on Warden loot chests and barrels, and the Warden with its anger. */
public class WardenESP extends Module {
    private final BooleanSetting timers = add(new BooleanSetting("Timers", "Countdown over every Warden chest", true));
    private final BooleanSetting remember = add(new BooleanSetting("Remember Chests", "Keeps the timers of other anarchies and worlds for 10 minutes", true));
    private final BooleanSetting barrels = add(new BooleanSetting("Barrels", "Also track loot barrels", true));
    private final BooleanSetting wardens = add(new BooleanSetting("Wardens", "Box and label on the Warden with how angry it is", true));
    private final ModeSetting style = add(new ModeSetting("Highlight", "How the boxes are drawn", "Both", List.of("Both", "Outline", "Fill")));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Boxes are seen through blocks", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How far to look, blocks", 64, 8, 128, 8));
    private final NumberSetting soon = add(new NumberSetting("Soon", "Turns yellow with this many seconds left", 30, 5, 180, 5));
    private final NumberSetting fillAlpha = add(new NumberSetting("Fill Alpha", "How strong the box fill is", 35, 0, 150, 5));

    private final Map<BlockPos, WardenChestTimer> chests = new HashMap<>();
    private final Map<String, Map<BlockPos, WardenChestTimer>> remembered = new HashMap<>();
    private String memoryKey;
    private ClientLevel world;
    private long lastScan = Long.MIN_VALUE;

    public WardenESP() {
        super("WardenESP", "Timers and colored boxes on Warden chests and barrels, and the Warden with its anger", Category.RENDER);
        fillAlpha.visibleWhen(() -> !style.is("Outline"));
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    private void clear() {
        chests.clear();
        world = null;
        lastScan = Long.MIN_VALUE;
        memoryKey = null;
    }

    @Override
    protected void onEnable() {
        clear();
        remembered.clear();
    }

    @Override
    protected void onDisable() {
        clear();
        remembered.clear();
    }

    private void switchWorld() {
        if (memoryKey != null && remember.isEnabled() && !chests.isEmpty()) remembered.put(memoryKey, new HashMap<>(chests));
        if (remembered.size() > 32) remembered.clear();
        clear();
        world = Minecraft.getInstance().level;
    }

    private String currentMemoryKey() {
        try {
            for (var objective : world.getScoreboard().getObjectives()) {
                String title = objective.getDisplayName().getString();
                int index = title.indexOf("Анархия-");
                if (index < 0) continue;
                String digits = title.substring(index + 8).replaceAll("\\D", "");
                if (!digits.isEmpty()) return "an" + digits + "|" + world.dimension().identifier();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) switchWorld();
        if (world == null || mc.player == null) return;
        long now = now();
        if (lastScan != Long.MIN_VALUE && now - lastScan < 200L) return;
        lastScan = now;
        if (memoryKey == null && remember.isEnabled()) {
            memoryKey = currentMemoryKey();
            Map<BlockPos, WardenChestTimer> restored = memoryKey == null ? null : remembered.remove(memoryKey);
            if (restored != null) restored.forEach(chests::putIfAbsent);
        }
        if (!remember.isEnabled()) chests.clear();
        double radiusSq = range.get() * range.get();
        Map<BlockPos, WardenChestTimer.Signal> signals = new HashMap<>();
        for (Entity entity : world.entitiesForRendering()) {
            if (mc.player.distanceToSqr(entity) > radiusSq || entity.getCustomName() == null) continue;
            WardenChestTimer.Signal signal = WardenChestTimer.parse(entity.getCustomName().getString());
            if (signal == null) continue;
            BlockPos pos = chestBelow(entity.blockPosition());
            if (pos != null) signals.merge(pos, signal, WardenChestTimer::prefer);
        }
        signals.forEach((pos, signal) -> chests.computeIfAbsent(pos, k -> new WardenChestTimer()).observe(signal, now));
        int chunks = (int) Math.ceil(range.get() / 16);
        var origin = mc.player.chunkPosition();
        for (int x = origin.x() - chunks; x <= origin.x() + chunks; x++) {
            for (int z = origin.z() - chunks; z <= origin.z() + chunks; z++) {
                var chunk = world.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values()) {
                    BlockPos pos = be.getBlockPos();
                    if (signals.containsKey(pos) || mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > radiusSq) continue;
                    boolean open = be instanceof ChestBlockEntity chest && chest.getOpenNess(1F) > 0.25F
                        || barrels.isEnabled() && be instanceof BarrelBlockEntity barrel && barrel.getBlockState().hasProperty(BarrelBlock.OPEN)
                        && barrel.getBlockState().getValue(BarrelBlock.OPEN);
                    if (open) chests.computeIfAbsent(pos.immutable(), k -> new WardenChestTimer()).observe(new WardenChestTimer.Signal(WardenChestTimer.Kind.READY, 0), now);
                }
            }
        }
        chests.entrySet().removeIf(e -> (!remember.isEnabled() && e.getValue().stale(now)) || e.getValue().forgotten(now)
            || world.hasChunkAt(e.getKey()) && !tracked(world.getBlockState(e.getKey()).getBlock()));
    }

    private boolean tracked(Block block) {
        return block instanceof ChestBlock || barrels.isEnabled() && block instanceof BarrelBlock;
    }

    private BlockPos chestBelow(BlockPos pos) {
        for (int dy = 0; dy >= -3; dy--) {
            BlockPos candidate = pos.offset(0, dy, 0);
            if (world.hasChunkAt(candidate) && tracked(world.getBlockState(candidate).getBlock())) return candidate.immutable();
        }
        return null;
    }

    private List<Warden> visibleWardens() {
        List<Warden> list = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (!wardens.isEnabled() || world == null || mc.player == null) return list;
        double radiusSq = range.get() * range.get();
        for (Entity entity : world.entitiesForRendering()) {
            if (entity instanceof Warden warden && warden.isAlive() && mc.player.distanceToSqr(warden) <= radiusSq) list.add(warden);
        }
        return list;
    }

    private static int wardenColor(int anger) {
        return anger >= 80 ? 0xFFFF5A5A : anger >= 40 ? 0xFFFFC14D : 0xFF73E69C;
    }

    private static String wardenMood(int anger) {
        return anger >= 80 ? "злой" : anger >= 40 ? "встревожен" : "спокоен";
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (world == null || world != mc.level || mc.player == null) return;
        List<Warden> shown = visibleWardens();
        if (chests.isEmpty() && shown.isEmpty()) return;
        World3D.Mesh mesh = event.world.mesh(throughWalls.isEnabled() ? World3D.Layer.GLOW_XRAY : World3D.Layer.GLOW);
        Vec3 camera = event.world.camera();
        long now = now();
        double radiusSq = range.get() * range.get();
        for (var e : chests.entrySet()) {
            BlockPos pos = e.getKey();
            if (!world.hasChunkAt(pos) || mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > radiusSq) continue;
            var state = world.getBlockState(pos);
            if (!tracked(state.getBlock())) continue;
            var shape = state.getShape(world, pos);
            if (shape.isEmpty()) continue;
            box(mesh, camera, shape.bounds().move(pos).inflate(0.002), e.getValue().status(now, soon.getInt()).color);
        }
        for (Warden warden : shown) {
            Vec3 smooth = warden.getPosition(event.partialTicks);
            box(mesh, camera, warden.getBoundingBox().move(smooth.subtract(warden.position())).inflate(0.05), wardenColor(warden.getClientAngerLevel()));
        }
        mesh.submit();
    }

    private void box(World3D.Mesh mesh, Vec3 camera, AABB b, int color) {
        if (!style.is("Outline") && fillAlpha.getInt() > 0) {
            Vec3 center = b.getCenter();
            JapanFx.box(mesh, center, new Vec3(b.getXsize() / 2, 0, 0), new Vec3(0, b.getYsize() / 2, 0), new Vec3(0, 0, b.getZsize() / 2),
                Color.withAlpha(color, fillAlpha.getInt()));
        }
        if (style.is("Fill")) return;
        int line = Color.withAlpha(color, 230);
        Vec3[] p = {
            new Vec3(b.minX, b.minY, b.minZ), new Vec3(b.maxX, b.minY, b.minZ), new Vec3(b.maxX, b.minY, b.maxZ), new Vec3(b.minX, b.minY, b.maxZ),
            new Vec3(b.minX, b.maxY, b.minZ), new Vec3(b.maxX, b.maxY, b.minZ), new Vec3(b.maxX, b.maxY, b.maxZ), new Vec3(b.minX, b.maxY, b.maxZ) };
        int[][] edges = { {0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7} };
        for (int[] edge : edges) JapanFx.streak(mesh, camera, p[edge[0]], p[edge[1]], 0.025, line, line);
    }

    @EventHandler
    private void onHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (world == null || world != mc.level || mc.player == null || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        float partial = Projector.partialTicks(event.tickDelta);
        for (Warden warden : visibleWardens()) {
            int anger = warden.getClientAngerLevel();
            Vec3 at = warden.getPosition(partial).add(0, warden.getBbHeight() + 0.6, 0);
            label(r, at, "Варден · " + wardenMood(anger) + " " + anger + " · " + Math.round(mc.player.distanceTo(warden)) + " м", wardenColor(anger));
        }
        if (!timers.isEnabled()) return;
        long now = now();
        double radiusSq = range.get() * range.get();
        for (var e : chests.entrySet()) {
            BlockPos pos = e.getKey();
            if (!world.hasChunkAt(pos) || mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > radiusSq) continue;
            label(r, new Vec3(pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5), e.getValue().label(now), e.getValue().status(now, soon.getInt()).color);
        }
    }

    private static void label(Renderer2D r, Vec3 at, String text, int color) {
        float[] screen = Projector.toScreen(at);
        if (screen == null) return;
        float size = 9;
        float width = Theme.MEDIUM.width(text, size) + 18;
        float height = 15;
        float left = screen[0] - width / 2;
        float top = screen[1] - height / 2;
        r.rect(left, top, width, height, 5, 0xE6101012);
        r.circle(left + 7, screen[1], 2.5f, color);
        r.text(Theme.MEDIUM, text, left + 13, Theme.textY(Theme.MEDIUM, size, screen[1]), size, color);
    }
}
