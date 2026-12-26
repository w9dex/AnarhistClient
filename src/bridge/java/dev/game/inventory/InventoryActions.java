package dev.game.inventory;

import dev.game.combat.CombatMemory;
import dev.core.event.game.TickEvent;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.ArrayDeque;
import java.util.Deque;

public final class InventoryActions {
    private static final InventoryActions INSTANCE = new InventoryActions();
    private static final long STOP_MS = 120;

    public record Click(int slot, int button, ContainerInput input) {
        public static Click pickup(int slot) {
            return new Click(slot, 0, ContainerInput.PICKUP);
        }

        public static Click quickMove(int slot) {
            return new Click(slot, 0, ContainerInput.QUICK_MOVE);
        }

        public static Click swap(int slot, int hotbarOrOffhand) {
            return new Click(slot, hotbarOrOffhand, ContainerInput.SWAP);
        }

        public static Click throwStack(int slot) {
            return new Click(slot, 1, ContainerInput.THROW);
        }
    }

    private final Deque<Click> queue = new ArrayDeque<>();
    private boolean urgent;
    private volatile boolean frozen;
    private long stopStarted;
    private int releaseIn = -1;

    private InventoryActions() {
    }

    public static InventoryActions get() {
        return INSTANCE;
    }

    public static boolean frozen() {
        return INSTANCE.frozen;
    }

    public boolean urgentPending() {
        return urgent && (!queue.isEmpty() || releaseIn >= 0);
    }

    public boolean busy() {
        return !queue.isEmpty() || releaseIn >= 0;
    }

    public void enqueue(Click... clicks) {
        enqueue(false, clicks);
    }

    public void enqueue(boolean urgent, Click... clicks) {
        if (queue.isEmpty() && releaseIn < 0) {
            stopStarted = 0;
            this.urgent = urgent;
        } else {
            this.urgent |= urgent;
        }
        if (urgent) {
            for (int i = clicks.length - 1; i >= 0; i--) queue.addFirst(clicks[i]);
        } else {
            for (Click click : clicks) queue.add(click);
        }
    }

    public static boolean canClick() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.gameMode != null && (mc.gui.screen() == null || mc.gui.screen() instanceof InventoryScreen)
            && mc.player.containerMenu == mc.player.inventoryMenu && mc.player.containerMenu.getCarried().isEmpty();
    }

    public static int menuSlot(int inventoryIndex) {
        if (inventoryIndex == Inventory.SLOT_OFFHAND) return InventoryMenu.SHIELD_SLOT;
        if (inventoryIndex < 9) return InventoryMenu.USE_ROW_SLOT_START + inventoryIndex;
        return inventoryIndex;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            queue.clear();
            frozen = false;
            releaseIn = -1;
            return;
        }
        if (releaseIn >= 0) {
            if (releaseIn-- == 0) frozen = false;
            if (queue.isEmpty()) return;
        }
        if (queue.isEmpty()) {
            frozen = false;
            return;
        }
        if (!urgent && releaseIn < 0 && stopStarted == 0 && CombatMemory.get().lockedTarget() != null) return;
        boolean inScreen = mc.gui.screen() instanceof InventoryScreen;
        if (mc.gui.screen() != null && !inScreen) {
            queue.clear();
            frozen = false;
            return;
        }
        if (dev.features.movement.GuiMove.instantSwaps()) {
            while (!queue.isEmpty()) {
                Click next = queue.poll();
                mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, next.slot, next.button, next.input, player);
            }
            if (!inScreen && mc.getConnection() != null) {
                mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundContainerClosePacket(player.inventoryMenu.containerId));
            }
            frozen = false;
            releaseIn = 0;
            urgent = false;
            return;
        }
        if (!inScreen) {
            frozen = true;
            if (stopStarted == 0) stopStarted = System.currentTimeMillis();
            double speed = Math.hypot(player.getDeltaMovement().x, player.getDeltaMovement().z);
            boolean stopped = System.currentTimeMillis() - stopStarted >= STOP_MS && (speed < 0.02 || !player.onGround());
            if (!stopped || player.isSprinting()) return;
        }
        Click click = queue.poll();
        mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, click.slot, click.button, click.input, player);
        if (queue.isEmpty()) {
            releaseIn = 1;
            urgent = false;
        }
    }
}
