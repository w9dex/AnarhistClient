package dev.features.rw;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.ChatUtil;
import dev.game.inventory.InventoryActions;
import dev.game.inventory.PlayerInv;
import dev.gfx.world.BoxFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class RwHelper extends Module {
    private static final double CAGE_RADIUS = 3.5;
    private static final long ANTI_FLY_MS = 60_000;
    private static final int SNEAK_TICKS = 3;
    private static final int[][] CAGE = buildCage();

    private final Map<RwServer.Gadget, KeybindSetting> keys = new EnumMap<>(RwServer.Gadget.class);
    private final NumberSetting distance = add(new NumberSetting("Target Distance", "How close a player must be to show the trap preview on them", 6, 2, 12, 0.5));
    private final NumberSetting delay = add(new NumberSetting("Swap Delay", "Milliseconds between moving the item and using it", 60, 0, 300, 5));
    private final BooleanSetting preview = add(new BooleanSetting("Trap Preview", "While holding a trap, show the area it covers around the nearest player", true));
    private final BooleanSetting antiFlyZone = add(new BooleanSetting("Anti Fly Zone", "Draw the chunk covered by an activated Anti Fly", true));

    private enum Stage { PREPARE, ACT, SNEAK, RESTORE }

    private RwServer.@Nullable Gadget current;
    private Stage stage = Stage.PREPARE;
    private int previousHotbar = -1;
    private int swapSlot = -1;
    private int swapTarget = -1;
    private long readyAt;
    private int sneakTicks;

    private boolean wasSneaking;
    private long antiFlyStart = -1;
    private @Nullable ChunkPos antiFlyChunk;
    private double antiFlyY;

    public RwHelper() {
        super("RwHelper", "Uses ReallyWorld donate items with a key each and previews their area", Category.MISC);
        for (RwServer.Gadget gadget : RwServer.Gadget.values()) {
            String hint = gadget.trap() ? "Finds the item and uses it, then puts it back" : "Moves the item to the off hand, sneaks to fire it, then puts it back";
            keys.put(gadget, add(new KeybindSetting(gadget.label, hint, KeybindSetting.NONE)));
        }
    }

    public double targetDistance() {
        return distance.get();
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Press && trigger(event.key)) event.setCancelled(true);
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (event.action == KeyAction.Press && trigger(KeybindSetting.mouse(event.button))) event.setCancelled(true);
    }

    private boolean trigger(int key) {
        for (Map.Entry<RwServer.Gadget, KeybindSetting> entry : keys.entrySet()) {
            if (entry.getValue().isBound() && entry.getValue().matches(key)) return start(entry.getKey());
        }
        return false;
    }

    private boolean start(RwServer.Gadget gadget) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (current != null || player == null || mc.gui.screen() != null) return false;
        Inventory inv = player.getInventory();
        boolean inOffhand = gadget.matches(player.getOffhandItem());
        int index = inOffhand ? Inventory.SLOT_OFFHAND : PlayerInv.find(gadget::matches);
        if (index < 0) {
            ChatUtil.warn(Lang.format("%s not found", Lang.tr(gadget.label)));
            return true;
        }
        current = gadget;
        stage = Stage.ACT;
        readyAt = 0;
        previousHotbar = -1;
        swapSlot = -1;
        if (gadget.trap()) {
            if (inOffhand) return true;
            if (index < 9) {
                previousHotbar = inv.getSelectedSlot();
                PlayerInv.select(index);
            } else {
                if (!queueSwap(index, inv.getSelectedSlot())) return cancel();
            }
        } else if (!inOffhand) {
            if (!queueSwap(index, Inventory.SLOT_OFFHAND)) return cancel();
        }
        return true;
    }

    private boolean queueSwap(int index, int target) {
        if (InventoryActions.get().busy() || !InventoryActions.canClick()) return false;
        InventoryActions.get().enqueue(InventoryActions.Click.swap(InventoryActions.menuSlot(index), target));
        swapSlot = index;
        swapTarget = target;
        readyAt = System.currentTimeMillis() + delay.getInt();
        return true;
    }

    private boolean cancel() {
        current = null;
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        trackAntiFly(player);
        if (current == null) return;
        if (InventoryActions.get().busy() || System.currentTimeMillis() < readyAt) return;

        switch (stage) {
            case ACT -> {
                if (current.trap()) {
                    InteractionHand hand = current.matches(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                        : current.matches(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
                    if (hand != null && mc.gameMode != null) mc.gameMode.useItem(player, hand);
                    stage = Stage.RESTORE;
                } else if (current.matches(player.getOffhandItem())) {
                    mc.options.keyShift.setDown(true);
                    sneakTicks = SNEAK_TICKS;
                    stage = Stage.SNEAK;
                } else {
                    stage = Stage.RESTORE;
                }
            }
            case SNEAK -> {
                if (--sneakTicks <= 0) {
                    mc.options.keyShift.setDown(false);
                    readyAt = System.currentTimeMillis() + delay.getInt();
                    stage = Stage.RESTORE;
                }
            }
            case RESTORE -> finish();
            default -> {
            }
        }
    }

    private void finish() {
        if (swapSlot >= 0 && InventoryActions.canClick()) {
            InventoryActions.get().enqueue(InventoryActions.Click.swap(InventoryActions.menuSlot(swapSlot), swapTarget));
        }
        if (previousHotbar >= 0) PlayerInv.select(previousHotbar);
        current = null;
        swapSlot = -1;
        previousHotbar = -1;
        stage = Stage.PREPARE;
    }

    private void trackAntiFly(LocalPlayer player) {
        boolean sneaking = player.isShiftKeyDown();
        if (sneaking && !wasSneaking && RwServer.Gadget.ANTI_FLY.matches(player.getOffhandItem())
            && !player.getCooldowns().isOnCooldown(player.getOffhandItem())) {
            antiFlyStart = System.currentTimeMillis();
        }
        wasSneaking = sneaking;
        if (antiFlyStart >= 0) {
            if (System.currentTimeMillis() - antiFlyStart > ANTI_FLY_MS) {
                antiFlyStart = -1;
                antiFlyChunk = null;
            } else {
                antiFlyChunk = player.chunkPosition();
                antiFlyY = player.getY();
            }
        }
    }

    @EventHandler
    private void onRender(WorldRenderEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self == null || mc.level == null) return;
        boolean zone = antiFlyZone.isEnabled() && antiFlyChunk != null;
        RwServer.Gadget held = heldTrap(self);
        Player target = preview.isEnabled() && held != null ? nearest(self, event.partialTicks) : null;
        if (!zone && target == null) return;

        World3D.Mesh mesh = event.world.mesh(World3D.Layer.GLOW);
        Vec3 cam = event.world.camera();
        int accent = Theme.accentNow();
        float time = (System.currentTimeMillis() % 100_000) / 1000f;
        float pulse = 0.75f + 0.25f * Mth.sin(time * 3);

        if (zone) {
            double x0 = antiFlyChunk.getMinBlockX(), z0 = antiFlyChunk.getMinBlockZ();
            double y0 = antiFlyY - 1, y1 = antiFlyY + 8;
            float left = 1 - (System.currentTimeMillis() - antiFlyStart) / (float) ANTI_FLY_MS;
            int base = 0xFF6FB7FF;
            BoxFx.faces(mesh, x0, y0, z0, x0 + 16, y1, z0 + 16, 0b111100, Color.withAlpha(base, 0.06f * pulse));
            BoxFx.edges(mesh, cam.x, cam.y, cam.z, x0, y0, z0, x0 + 16, y1, z0 + 16, BoxFx.ALL_EDGES, 0.035,
                Color.withAlpha(base, 0.2f), Color.withAlpha(base, 0.5f + 0.4f * left));
        }

        if (target != null) {
            double px = Mth.lerp(event.partialTicks, target.xo, target.getX());
            double py = Mth.lerp(event.partialTicks, target.yo, target.getY());
            double pz = Mth.lerp(event.partialTicks, target.zo, target.getZ());
            BlockPos center = BlockPos.containing(px, py, pz).above();
            int base = held == RwServer.Gadget.ENDER_TRAP ? 0xFFB070FF : accent;
            int fill = Color.withAlpha(base, 0.07f * pulse);
            for (int[] face : CAGE) {
                double x = center.getX() + face[0], y = center.getY() + face[1], z = center.getZ() + face[2];
                BoxFx.faces(mesh, x, y, z, x + 1, y + 1, z + 1, face[3], fill);
            }
            double r = CAGE_RADIUS;
            BoxFx.edges(mesh, cam.x, cam.y, cam.z, center.getX() + 0.5 - r, center.getY() + 0.5 - r, center.getZ() + 0.5 - r,
                center.getX() + 0.5 + r, center.getY() + 0.5 + r, center.getZ() + 0.5 + r, BoxFx.ALL_EDGES, 0.02,
                Color.withAlpha(base, 0.15f), Color.withAlpha(base, 0.6f * pulse));
        }
        mesh.submit();
    }

    private static RwServer.@Nullable Gadget heldTrap(LocalPlayer player) {
        RwServer.Gadget main = RwServer.identify(player.getMainHandItem());
        if (main != null && main.trap()) return main;
        RwServer.Gadget off = RwServer.identify(player.getOffhandItem());
        return off != null && off.trap() ? off : null;
    }

    private @Nullable Player nearest(LocalPlayer self, float partialTicks) {
        Player best = null;
        double bestDist = distance.get() * distance.get();
        for (Player player : self.level().players()) {
            if (player == self || !player.isAlive() || player.isSpectator()) continue;
            double d = player.distanceToSqr(self);
            if (d <= bestDist) {
                bestDist = d;
                best = player;
            }
        }
        return best;
    }

    private static int[][] buildCage() {
        int n = (int) Math.ceil(CAGE_RADIUS);
        double r2 = CAGE_RADIUS * CAGE_RADIUS;
        List<int[]> out = new ArrayList<>();
        for (int x = -n; x <= n; x++) {
            for (int y = -n; y <= n; y++) {
                for (int z = -n; z <= n; z++) {
                    if (!inside(x, y, z, r2)) continue;
                    int mask = 0;
                    if (!inside(x, y - 1, z, r2)) mask |= 1;
                    if (!inside(x, y + 1, z, r2)) mask |= 2;
                    if (!inside(x, y, z - 1, r2)) mask |= 4;
                    if (!inside(x, y, z + 1, r2)) mask |= 8;
                    if (!inside(x - 1, y, z, r2)) mask |= 16;
                    if (!inside(x + 1, y, z, r2)) mask |= 32;
                    if (mask != 0) out.add(new int[]{x, y, z, mask});
                }
            }
        }
        return out.toArray(new int[0][]);
    }

    private static boolean inside(int x, int y, int z, double r2) {
        return x * x + y * y + z * z <= r2;
    }

    private void reset() {
        antiFlyStart = -1;
        antiFlyChunk = null;
        wasSneaking = false;
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        reset();
        current = null;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        reset();
        current = null;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (current != null && mc.player != null) {
            if (stage == Stage.SNEAK) mc.options.keyShift.setDown(false);
            finish();
        }
        current = null;
        reset();
    }
}
