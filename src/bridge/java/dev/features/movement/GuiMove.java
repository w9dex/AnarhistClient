package dev.features.movement;

import com.mojang.blaze3d.platform.InputConstants;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.entity.player.Input;

import java.util.ArrayList;
import java.util.List;

public class GuiMove extends Module {
    private final ModeSetting bypass = add(new ModeSetting("Bypass",
        "None: just walk. Grim: clicks and closes made while moving go out after a one-tick stop. FunTime: the same in chests too, with a short stop before the close",
        "None", List.of("None", "Grim", "FunTime")));

    private static final int MAX_STOP_TICKS = 4;

    private final List<ServerboundContainerClickPacket> held = new ArrayList<>();
    private boolean flushing;
    private ServerboundContainerClosePacket pendingClose;
    private int stopTicks;
    private boolean stopping;
    private int stoppedFor;

    public static boolean instantSwaps() {
        GuiMove module = dev.boot.Ruhtles.MODULES == null ? null : dev.boot.Ruhtles.MODULES.get(GuiMove.class);
        return module != null && module.isEnabled() && module.bypass.is("Grim");
    }

    public GuiMove() {
        super("GuiMove", "Walk with the inventory and other screens open", Category.MOVEMENT);
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (!held.isEmpty() || pendingClose != null)) send(mc);
        held.clear();
        pendingClose = null;
        stopTicks = 0;
        stopping = false;
        stoppedFor = 0;
    }

    private static boolean typing(Screen screen) {
        return screen instanceof ChatScreen || screen instanceof AbstractSignEditScreen || screen instanceof AnvilScreen
            || screen instanceof AbstractCommandBlockEditScreen || screen instanceof BookEditScreen
            || screen instanceof dev.ui.clickgui.ClickGuiScreen gui && gui.typing();
    }

    private boolean canWalk(Screen screen) {
        if (screen == null || typing(screen)) return false;
        if (bypass.is("None")) return true;
        return holdsClicks(screen) || !(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>);
    }

    private boolean holdsClicks(Screen screen) {
        return screen instanceof InventoryScreen || bypass.is("FunTime") && screen instanceof ContainerScreen;
    }

    private static boolean moving(Minecraft mc) {
        return mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown()
            || mc.options.keyJump.isDown();
    }

    private static boolean grimSafe(LocalPlayer player) {
        Input input = player.input.keyPresses;
        if (input.forward() || input.backward() || input.left() || input.right() || input.jump() || input.shift()) return false;
        return !player.isSprinting() || player.isSwimming() && !player.onGround();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            held.clear();
            pendingClose = null;
            stopping = false;
            stopTicks = 0;
            return;
        }
        if (stopping) {
            letGo(mc);
            return;
        }
        if (stopTicks > 0) {
            syncKeys(mc, false);
            if (--stopTicks == 0) flushFunTime(mc);
            return;
        }
        if (canWalk(mc.gui.screen())) syncKeys(mc, true);
    }

    @EventHandler
    private void onPostTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !bypass.is("Grim") || held.isEmpty() && pendingClose == null) return;
        boolean safe = grimSafe(mc.player);
        if (!safe && stopping && ++stoppedFor < MAX_STOP_TICKS) return;
        if (!safe && !stopping) return;
        send(mc);
        boolean wasStopping = stopping;
        stopping = false;
        stoppedFor = 0;
        if (wasStopping && (mc.gui.screen() == null || canWalk(mc.gui.screen()))) syncKeys(mc, true);
    }

    private void startStop(Minecraft mc) {
        if (!stopping) stoppedFor = 0;
        stopping = true;
        letGo(mc);
    }

    private static void letGo(Minecraft mc) {
        syncKeys(mc, false);
        mc.options.keyShift.setDown(false);
    }

    private static void syncKeys(Minecraft mc, boolean fromKeyboard) {
        KeyMapping[] keys = { mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, mc.options.keySprint };
        for (KeyMapping key : keys) {
            InputConstants.Key bound = InputConstants.getKey(key.saveString());
            if (bound.getType() != InputConstants.Type.KEYBOARD) continue;
            key.setDown(fromKeyboard && InputConstants.isKeyDown(bound.getValue()));
        }
    }

    private void send(Minecraft mc) {
        ServerboundContainerClosePacket close = pendingClose;
        List<ServerboundContainerClickPacket> clicks = new ArrayList<>(held);
        pendingClose = null;
        held.clear();
        if (mc.getConnection() == null) return;
        flushing = true;
        try {
            for (ServerboundContainerClickPacket click : clicks) mc.getConnection().send(click);
            if (close != null) mc.getConnection().send(close);
        } finally {
            flushing = false;
        }
    }

    private void flushFunTime(Minecraft mc) {
        if (pendingClose == null) {
            held.clear();
            return;
        }
        send(mc);
        syncKeys(mc, true);
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (bypass.is("None") || flushing) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (bypass.is("Grim")) onSendGrim(mc, event);
        else onSendFunTime(mc, event);
    }

    private void onSendGrim(Minecraft mc, PacketEvent.Send event) {
        Packet<?> packet = event.packet;
        boolean click = packet instanceof ServerboundContainerClickPacket;
        boolean close = packet instanceof ServerboundContainerClosePacket;
        if (!click && !close) return;
        if (held.isEmpty() && pendingClose == null && grimSafe(mc.player)) return;
        event.setCancelled(true);
        if (click) {
            held.add((ServerboundContainerClickPacket) packet);
            if (!(mc.gui.screen() instanceof InventoryScreen)) startStop(mc);
        } else {
            pendingClose = (ServerboundContainerClosePacket) packet;
            startStop(mc);
        }
    }

    private void onSendFunTime(Minecraft mc, PacketEvent.Send event) {
        Packet<?> packet = event.packet;
        if (packet instanceof ServerboundContainerClickPacket click && holdsClicks(mc.gui.screen()) && moving(mc)) {
            held.add(click);
            event.setCancelled(true);
        } else if (packet instanceof ServerboundContainerClosePacket close && !held.isEmpty()) {
            event.setCancelled(true);
            pendingClose = close;
            stopTicks = 2;
        }
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (bypass.is("Grim") && event.packet instanceof ClientboundContainerClosePacket close && close.getContainerId() == 0) event.setCancelled(true);
    }
}
