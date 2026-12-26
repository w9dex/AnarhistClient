package dev.features.visuals;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.world.BlockUpdateEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.Projector;
import dev.lib.Color;
import dev.mixin.gui.BossHealthOverlayAccessor;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Traps and platforms ("трапка", "пласт") from any server: a burst of blocks that appears at once in the shape of a box
 * around a spot, or a flat plate, gets a countdown over it and a line on screen while you stand inside.
 * Unlike StructureInfo it does not need the exact blocks of a FunTime trap, only the shape.
 */
public class TrapTimer extends Module {
    private static final int GREEN = 0xFF52E07A;
    private static final int YELLOW = 0xFFFFD447;
    private static final int RED = 0xFFFF3B3B;
    private static final float TEXT = 9;
    private static final int MAX_BLOCKS = 600;
    private static final int MAX_SIZE = 11;

    private final BooleanSetting labels = add(new BooleanSetting("Labels", "Seconds left over every trap and platform", true));
    private final BooleanSetting insideHud = add(new BooleanSetting("Inside Timer", "A line at the top of the screen while you are inside a trap", true));
    private final BooleanSetting platforms = add(new BooleanSetting("Platforms", "Also time flat walls and floors, not only boxes", true));
    private final NumberSetting trapTime = add(new NumberSetting("Trap Time", "How long a trap stands, in seconds", 15, 3, 120, 1));
    private final NumberSetting wallTime = add(new NumberSetting("Wall Time", "How long an upright platform stands, in seconds", 20, 3, 120, 1));
    private final NumberSetting floorTime = add(new NumberSetting("Floor Time", "How long a flat platform stands, in seconds", 60, 3, 180, 1));
    private final NumberSetting minBlocks = add(new NumberSetting("Min Blocks", "Fewest blocks appearing at once that count as a trap", 14, 6, 60, 1));
    private final NumberSetting range = add(new NumberSetting("Range", "How far away traps are noticed and shown", 48, 8, 128, 4));

    private enum Kind {
        TRAP("Trap"), PLATFORM("Platform");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    private static final class Structure {
        final Kind kind;
        final AABB bounds;
        final Set<BlockPos> blocks;
        final long start;
        final long duration;
        final @Nullable String owner;
        int removed;

        Structure(Kind kind, AABB bounds, Set<BlockPos> blocks, long start, long duration, @Nullable String owner) {
            this.kind = kind;
            this.bounds = bounds;
            this.blocks = blocks;
            this.start = start;
            this.duration = duration;
            this.owner = owner;
        }

        long left(long now) {
            return Math.max(0, duration - (now - start));
        }

        float progress(long now) {
            return Math.clamp((now - start) / (float) duration, 0, 1);
        }
    }

    private final Set<BlockPos> burst = new HashSet<>();
    private final List<Structure> structures = new ArrayList<>();
    private int ticks;
    private int burstStart;
    private int burstLast;

    public TrapTimer() {
        super("TrapTimer", "A countdown over traps and platforms that pop up around players", Category.RENDER);
        alias("трапка", "пласт", "trap");
    }

    @Override
    protected void onDisable() {
        burst.clear();
        structures.clear();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        burst.clear();
        structures.clear();
    }

    @EventHandler
    private void onBlock(BlockUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        BlockPos pos = event.blockPos;
        BlockState was = event.oldState, now = event.newState;
        if (!now.isAir() && (was.isAir() || was.canBeReplaced()) && now.getFluidState().isEmpty()
            && !now.getCollisionShape(mc.level, pos).isEmpty()) {
            double r = range.get();
            if (pos.distToCenterSqr(player.position()) > r * r) return;
            if (burst.isEmpty()) burstStart = ticks;
            burstLast = ticks;
            if (burst.size() < MAX_BLOCKS) burst.add(pos.immutable());
        } else if (now.isAir() && !was.isAir()) {
            for (Structure s : structures) if (s.blocks.contains(pos)) s.removed++;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        ticks++;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            burst.clear();
            structures.clear();
            return;
        }
        long now = System.currentTimeMillis();
        // gone when the time is up or when most of its blocks have already disappeared
        structures.removeIf(s -> s.left(now) == 0 || s.removed * 2 > s.blocks.size());
        if (burst.isEmpty() || ticks - burstLast < 2 && ticks - burstStart < 20) return;
        Set<BlockPos> blocks = new HashSet<>(burst);
        burst.clear();
        if (blocks.size() >= minBlocks.getInt()) detect(mc, blocks, now);
    }

    private void detect(Minecraft mc, Set<BlockPos> blocks, long now) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : blocks) {
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
        }
        int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        if (sx > MAX_SIZE || sy > MAX_SIZE || sz > MAX_SIZE) return;
        AABB bounds = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);

        Kind kind = null;
        long duration = 0;
        if (isCage(blocks, bounds, sx, sy, sz)) {
            kind = Kind.TRAP;
            duration = (long) (trapTime.get() * 1000);
        } else if (platforms.isEnabled()) {
            boolean flat = sy == 1 && sx >= 3 && sz >= 3;
            boolean upright = (sx == 1 && sz >= 3 || sz == 1 && sx >= 3) && sy >= 3;
            int area = flat ? sx * sz : sx == 1 ? sy * sz : sy * sx;
            if ((flat || upright) && blocks.size() * 10 >= area * 6) {
                kind = Kind.PLATFORM;
                duration = (long) ((flat ? floorTime.get() : wallTime.get()) * 1000);
            }
        }
        if (kind == null) return;
        Kind found = kind;
        structures.removeIf(s -> s.kind == found && s.bounds.intersects(bounds));
        structures.add(new Structure(kind, bounds, blocks, now, duration, kind == Kind.TRAP ? caught(mc, bounds) : null));
    }

    /** A hollow box: blocks on all four sides and above the middle, and the middle itself left empty. */
    private static boolean isCage(Set<BlockPos> blocks, AABB bounds, int sx, int sy, int sz) {
        if (sx < 3 || sz < 3 || sy < 3) return false;
        Vec3 c = bounds.getCenter();
        boolean west = false, east = false, north = false, south = false, top = false;
        int inner = 0;
        for (BlockPos p : blocks) {
            double x = p.getX() + 0.5, y = p.getY() + 0.5, z = p.getZ() + 0.5;
            if (x <= c.x - 0.99) west = true;
            if (x >= c.x + 0.99) east = true;
            if (z <= c.z - 0.99) north = true;
            if (z >= c.z + 0.99) south = true;
            if (y >= c.y + 0.99) top = true;
            if (x > bounds.minX + 1 && x < bounds.maxX - 1 && y > bounds.minY + 1 && y < bounds.maxY - 1
                && z > bounds.minZ + 1 && z < bounds.maxZ - 1) inner++;
        }
        int innerVolume = (sx - 2) * (sy - 2) * (sz - 2);
        return west && east && north && south && top && inner * 2 < innerVolume;
    }

    /** The name of the player standing inside, if any. */
    private static @Nullable String caught(Minecraft mc, AABB bounds) {
        for (Player player : mc.level.players()) {
            if (inside(player.position(), bounds)) return player.getName().getString();
        }
        return null;
    }

    private static boolean inside(Vec3 at, AABB b) {
        return at.x >= b.minX && at.x < b.maxX && at.z >= b.minZ && at.z < b.maxZ && at.y >= b.minY - 1 && at.y < b.maxY + 1;
    }

    private static int timeColor(float progress) {
        if (progress < 0.5f) return Color.lerp(GREEN, YELLOW, progress * 2);
        return Color.lerp(YELLOW, RED, (progress - 0.5f) * 2);
    }

    @EventHandler
    private void onRenderHud(RenderHudEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (structures.isEmpty() || mc.player == null || mc.gui.hud.isHidden()) return;
        Renderer2D r = event.renderer;
        long now = System.currentTimeMillis();
        float insideY = topLine(mc);
        double max = range.get() * range.get();
        for (Structure s : structures) {
            Vec3 center = s.bounds.getCenter();
            if (center.distanceToSqr(mc.player.position()) > max) continue;
            float seconds = s.left(now) / 1000f;
            float progress = s.progress(now);
            if (insideHud.isEnabled() && s.kind == Kind.TRAP && inside(mc.player.position(), s.bounds)) {
                pill(r, Lang.tr("Inside a trap") + "  " + String.format(Locale.ROOT, "%.1fs", seconds), r.width() / 2, insideY + 8, seconds, progress);
                insideY += 19;
                continue;
            }
            if (!labels.isEnabled()) continue;
            float[] at = Projector.toScreen(new Vec3(center.x, s.bounds.maxY + 0.6, center.z));
            if (at == null) continue;
            String who = s.owner == null ? "" : " " + s.owner;
            String text = Lang.tr(s.kind.label) + who + "  " + String.format(Locale.ROOT, "%.1fs", seconds);
            pill(r, text, at[0], at[1], seconds, progress);
        }
    }

    /** Under the boss bars, like the other top lines. */
    private static float topLine(Minecraft mc) {
        float y = 14;
        try {
            int bars = ((BossHealthOverlayAccessor) mc.gui.hud.getBossOverlay()).ruhtles$events().size();
            int visible = Math.min(bars, Math.max(1, (int) Math.ceil((mc.getWindow().getGuiScaledHeight() / 3F - 12F) / 19F)));
            if (visible > 0) y = Math.max(y, 16F + 19F * visible);
        } catch (RuntimeException ignored) {
        }
        return y;
    }

    /** The TNTTimer pill: dark rounded box, colored text and a bar that runs out with the time. */
    private static void pill(Renderer2D r, String text, float cx, float cy, float seconds, float progress) {
        float width = Theme.BOLD.width(text, TEXT) + 12;
        float height = TEXT + 7;
        float x = cx - width / 2;
        float y = cy - height / 2;
        int c = timeColor(progress);
        boolean blink = seconds < 2 && ((int) (seconds * 8) & 1) == 0;
        r.shadow(x, y, width, height, height / 2, 8, Color.withAlpha(c, 0.35f));
        r.rect(x, y, width, height, height / 2, Color.withAlpha(0xFF101014, 0.82f));
        r.rect(x + 3, y + height - 2.5f, (width - 6) * (1 - progress), 1.5f, 0.75f, Color.withAlpha(c, 0.95f));
        r.text(Theme.BOLD, text, x + 6, Theme.textY(Theme.BOLD, TEXT, cy - 0.5f), TEXT, blink ? 0xFFFFFFFF : c);
    }
}
