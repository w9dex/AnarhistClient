package dev.scripting;

import dev.core.event.Cancellable;
import dev.core.event.bus.EventHandler;
import dev.core.event.client.ModuleToggleEvent;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.entity.player.BreakBlockEvent;
import dev.core.event.entity.player.InteractBlockEvent;
import dev.core.event.entity.player.PlayerDeathEvent;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.OpenScreenEvent;
import dev.core.event.game.ReceiveMessageEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.Setting;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.world.World3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A module declared by a user script (see dev.scripting.api). Handlers are filled by the Kotlin DSL while the script
 * runs; every handler is guarded and timed: an exception or a handler slower than the watchdog limit disables the
 * module and is reported in the script's result.
 */
public final class ScriptModule extends Module {
    /** Event names for {@link #on}. */
    public static final String TICK = "tick", RENDER_2D = "render2d", RENDER_3D = "render3d", PACKET_RECEIVE = "packetReceive",
        PACKET_SEND = "packetSend", CHAT = "chat", MODULE_TOGGLE = "moduleToggle", JOIN = "join", LEAVE = "leave", DEATH = "death",
        RESPAWN = "respawn", DIMENSION = "dimension", DAMAGE = "damage", ATTACK = "attack", BLOCK_BREAK = "blockBreak",
        BLOCK_PLACE = "blockPlace", INVENTORY = "inventory", CONTAINER_OPEN = "containerOpen", CONTAINER_CLOSE = "containerClose";

    public final String script;

    final List<Runnable> enable = new ArrayList<>();
    final List<Runnable> disable = new ArrayList<>();
    private final Map<String, List<Consumer<Object>>> handlers = new HashMap<>();

    private @Nullable Cancellable current;
    private float partialTicks;
    private double mouseX;
    private double mouseY;
    private boolean dead;

    // state the polled events compare against
    private @Nullable LocalPlayer lastPlayer;
    private boolean wasAlive = true;
    private float lastHealth = -1;
    private @Nullable Object lastDimension;
    private int lastInventory;
    private boolean containerOpen;

    public ScriptModule(String script, String name, String description, Category category, int key) {
        super(name, description, category, key);
        this.script = script;
    }

    public <S extends Setting<?>> S setting(S setting) {
        return add(setting);
    }


    public void onEnable(Runnable r) { enable.add(r); }
    public void onDisable(Runnable r) { disable.add(r); }

    @SuppressWarnings("unchecked")
    public <T> void on(String event, Consumer<T> handler) {
        handlers.computeIfAbsent(event, k -> new ArrayList<>()).add((Consumer<Object>) handler);
    }

    public void onTick(Runnable r) { on(TICK, v -> r.run()); }
    public void onRender2D(Consumer<Renderer2D> r) { on(RENDER_2D, r); }
    public void onRender3D(Consumer<World3D> r) { on(RENDER_3D, r); }
    public void onPacketReceive(Consumer<Packet<?>> r) { on(PACKET_RECEIVE, r); }
    public void onPacketSend(Consumer<Packet<?>> r) { on(PACKET_SEND, r); }
    public void onChat(Consumer<String> r) { on(CHAT, r); }

    /** Cancels the event being handled (packets, chat, attack, block break/place). Elsewhere it does nothing. */
    public void cancel() {
        if (current != null) current.setCancelled(true);
    }

    public float partialTicks() { return partialTicks; }
    public double mouseX() { return mouseX; }
    public double mouseY() { return mouseY; }

    /** Set when the script is unloaded: a stale module never turns back on. */
    void kill() {
        dead = true;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled && dead) return;
        super.setEnabled(enabled);
    }

    @Override
    protected void onEnable() {
        resetPolling();
        for (Runnable r : enable) if (!fire("onEnable", v -> r.run(), null)) return;
    }

    @Override
    protected void onDisable() {
        for (Runnable r : disable) {
            try {
                r.run();
            } catch (Throwable t) {
                ScriptManager.get().runtimeError(this, "onDisable", t);
            }
        }
    }

    private static boolean inGame() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null;
    }

    private boolean has(String event) {
        List<Consumer<Object>> list = handlers.get(event);
        return list != null && !list.isEmpty();
    }

    /** Runs a handler, timed by the watchdog; false when it failed (the module is then turned off). */
    private boolean fire(String where, Consumer<Object> handler, @Nullable Object value) {
        long started = System.nanoTime();
        ScriptManager.get().handlerStarted(this, where);
        try {
            handler.accept(value);
        } catch (Throwable t) {
            fail(where, t);
            return false;
        } finally {
            ScriptManager.get().handlerFinished();
        }
        long ms = (System.nanoTime() - started) / 1_000_000;
        if (ms > ScriptManager.get().watchdogMs()) {
            fail(where, new IllegalStateException("took " + ms + " ms, the limit is " + ScriptManager.get().watchdogMs() + " ms"));
            return false;
        }
        return true;
    }

    private void fireAll(String event, @Nullable Object value) {
        List<Consumer<Object>> list = handlers.get(event);
        if (list == null) return;
        for (Consumer<Object> handler : list) if (!fire(event, handler, value)) return;
    }

    private void fireCancellable(String event, Cancellable cancellable, @Nullable Object value) {
        if (!has(event)) return;
        Cancellable previous = current;
        current = cancellable;
        try {
            fireAll(event, value);
        } finally {
            current = previous;
        }
    }

    private void fail(String where, Throwable t) {
        ScriptManager.get().runtimeError(this, where, t);
        ScriptManager.get().runOnGame(() -> setEnabled(false));
    }

    // ---------------------------------------------------------------- bus events

    @EventHandler
    private void onTickEvent(TickEvent.Pre event) {
        if (!inGame()) return;
        poll();
        if (isEnabled()) fireAll(TICK, null);
    }

    @EventHandler
    private void onHudEvent(RenderHudEvent event) {
        if (!has(RENDER_2D) || !inGame()) return;
        partialTicks = event.tickDelta;
        mouseX = event.mouseX;
        mouseY = event.mouseY;
        fireAll(RENDER_2D, event.renderer);
    }

    @EventHandler
    private void onWorldEvent(WorldRenderEvent event) {
        if (!has(RENDER_3D) || !inGame()) return;
        partialTicks = event.partialTicks;
        fireAll(RENDER_3D, event.world);
    }

    @EventHandler
    private void onSendEvent(PacketEvent.Send event) {
        fireCancellable(PACKET_SEND, event, event.packet);
    }

    @EventHandler
    private void onReceiveEvent(PacketEvent.Receive event) {
        fireCancellable(PACKET_RECEIVE, event, event.packet);
    }

    @EventHandler
    private void onChatEvent(ReceiveMessageEvent event) {
        if (event.message != null) fireCancellable(CHAT, event, event.message.getString());
    }

    @EventHandler
    private void onToggleEvent(ModuleToggleEvent event) {
        if (event.module != this && has(MODULE_TOGGLE)) fireAll(MODULE_TOGGLE, new Object[] { event.module, event.enabled });
    }

    @EventHandler
    private void onJoinEvent(GameJoinedEvent event) {
        resetPolling();
        fireAll(JOIN, null);
    }

    @EventHandler
    private void onLeaveEvent(GameLeftEvent event) {
        fireAll(LEAVE, null);
    }

    @EventHandler
    private void onDeathEvent(PlayerDeathEvent event) {
        fireAll(DEATH, event.message == null ? "" : event.message.getString());
    }

    @EventHandler
    private void onAttackEvent(AttackEntityEvent event) {
        fireCancellable(ATTACK, event, event.entity);
    }

    @EventHandler
    private void onBreakEvent(BreakBlockEvent event) {
        fireCancellable(BLOCK_BREAK, event, event.blockPos);
    }

    @EventHandler
    private void onPlaceEvent(InteractBlockEvent event) {
        fireCancellable(BLOCK_PLACE, event, event.result);
    }

    @EventHandler
    private void onScreenEvent(OpenScreenEvent event) {
        boolean container = event.screen instanceof AbstractContainerScreen<?>;
        if (container) {
            containerOpen = true;
            fireAll(CONTAINER_OPEN, event.screen);
        } else if (containerOpen) {
            containerOpen = false;
            fireAll(CONTAINER_CLOSE, null);
        }
    }

    // ---------------------------------------------------------------- polled events

    private void resetPolling() {
        Minecraft mc = Minecraft.getInstance();
        lastPlayer = mc.player;
        wasAlive = mc.player == null || mc.player.isAlive();
        lastHealth = mc.player == null ? -1 : mc.player.getHealth();
        lastDimension = mc.level == null ? null : mc.level.dimension();
        lastInventory = inventoryHash();
    }

    private void poll() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        boolean alive = player.isAlive();
        if (alive && !wasAlive) fireAll(RESPAWN, null);
        wasAlive = alive;
        lastPlayer = player;

        Object dimension = mc.level.dimension();
        if (lastDimension != null && !dimension.equals(lastDimension)) fireAll(DIMENSION, dimension);
        lastDimension = dimension;

        float health = player.getHealth();
        if (lastHealth >= 0 && health < lastHealth && alive) fireAll(DAMAGE, lastHealth - health);
        lastHealth = health;

        if (has(INVENTORY)) {
            int hash = inventoryHash();
            if (hash != lastInventory) fireAll(INVENTORY, null);
            lastInventory = hash;
        }
    }

    private static int inventoryHash() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 0;
        int hash = 1;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            hash = hash * 31 + (stack.isEmpty() ? 0 : stack.getItem().hashCode() * 64 + stack.getCount());
        }
        return hash;
    }
}
