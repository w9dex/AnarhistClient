package dev.features.bots;

import dev.features.bots.store.BotAccount;
import dev.features.bots.store.BotAccountStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Per-tick work for the background sessions (Britva tickSessionConnections / tickSessionWorlds / tickReconnects):
 * their connections, screens and worlds tick inside their own context while the controlled session ticks normally.
 */
public final class BotTicker {
    private static final long CONNECT_TIMEOUT_MILLIS = 45000L;
    private static final long CONTROL_SWITCH_SETTLE_MILLIS = 500L;
    private static final Set<String> autoJoined = new HashSet<>();

    private BotTicker() {
    }

    static void reset() {
        autoJoined.clear();
    }

    /** Minecraft.tick HEAD. */
    public static void tickConnections() {
        BotLog.flush();
        BotManager manager = BotManager.get();
        Minecraft mc = Minecraft.getInstance();
        if (BotContext.swapped()) return;
        if (manager.sessions().isEmpty()) {
            if (mc.player != null && mc.getConnection() != null && hasAutoJoin()) manager.ensurePrimary();
            else return;
        }
        reattachPrimary(manager, mc);
        long now = System.currentTimeMillis();
        for (BotSession session : manager.sessions()) {
            if (session == manager.controlled()) continue;
            if (!session.isPrimary() && session.rawPlayer() == null && session.packetListener() == null && session.connectStartedAt() > 0
                && now - session.connectStartedAt() > CONNECT_TIMEOUT_MILLIS) {
                BotLog.say(session.nickname() + " did not join in 45 s, dropped");
                manager.stop(session, false);
                continue;
            }
            Connection connection = session.connection();
            if (connection == null) continue;
            manager.runAs(session, () -> {
                MultiPlayerGameMode gameMode = mc.gameMode;
                if (gameMode != null) gameMode.tick();
                else if (connection.isConnected()) connection.tick();
                else connection.handleDisconnection();
            });
            tickScreen(manager, session);
            if (!connection.isConnected()) continue;
            if (session.packetListener() == null && connection.getPacketListener() instanceof ClientPacketListener listener) {
                session.setPacketListener(listener);
                BotLog.debug(session.nickname(), "game phase started");
            }
            if (session.rawPlayer() == null) continue;
            if (!session.passwordSent && !session.password().isEmpty() && now - session.playerReadyAt > 1500) {
                session.passwordSent = true;
                session.sendChatOrCommand("/login " + session.password());
            }
            if (session.controlSwitchPending && now - session.playerReadyAt > CONTROL_SWITCH_SETTLE_MILLIS) {
                session.controlSwitchPending = false;
                BotControl.switchTo(session);
            }
        }
        tickReconnects(manager);
        tickAutoJoin(manager, mc);
    }

    private static void tickScreen(BotManager manager, BotSession session) {
        if (session.screen == null) return;
        manager.runAs(session, () -> {
            Screen screen = Minecraft.getInstance().gui.screen();
            if (screen == null) return;
            try {
                screen.tick();
            } catch (Throwable t) {
                BotLog.debug(session.nickname(), "screen tick " + screen.getClass().getSimpleName() + " failed: " + t);
            }
        });
    }

    /** After Minecraft.tick ticked the visible world's entities. */
    public static void tickWorlds() {
        BotManager manager = BotManager.get();
        if (BotContext.swapped() || manager.sessions().size() < 2) return;
        for (BotSession session : manager.sessions()) {
            if (session == manager.controlled() || session.rawPlayer() == null || session.rawLevel() == null || session.rawGameMode() == null) continue;
            manager.runAs(session, () -> {
                try {
                    Minecraft mc = Minecraft.getInstance();
                    ClientLevel level = mc.level;
                    LocalPlayer player = mc.player;
                    if (player != null && (player.input == null || player.input instanceof KeyboardInput)) player.input = new ClientInput();
                    if (player != null) BotFollow.apply(session, player);
                    if (player != null) BotBaritone.preTick(session, player);
                    BotModules.preTick(session);
                    if (level != null) {
                        level.tickEntities();
                        level.tick(() -> true);
                    }
                    if (player != null && !player.isPassenger() && level != null && !level.isTickingEntity(player)) level.tickNonPassenger(player);
                    if (player != null && !player.isRemoved()) player.sendChanges();
                    BotBaritone.postTick(session);
                    BotModules.postTick(session);
                    ClientPacketListener listener = session.packetListener();
                    if (listener != null) listener.send(ServerboundClientTickEndPacket.INSTANCE);
                } catch (Exception e) {
                    BotLog.debug(session.nickname(), "tick failed: " + e);
                }
            });
        }
    }

    /** The main account rejoined (new connection): the primary session follows it. */
    private static void reattachPrimary(BotManager manager, Minecraft mc) {
        BotSession primary = manager.primary();
        if (primary == null || primary != manager.controlled() || primary.isConnected()) return;
        ClientPacketListener listener = mc.getConnection();
        if (listener == null || !listener.getConnection().isConnected() || manager.sessionOf(listener.getConnection()) != null) return;
        Connection old = primary.connection();
        if (old != null) manager.unregister(old);
        primary.setPacketListener(listener);
        primary.setConnection(listener.getConnection());
        manager.register(listener.getConnection(), primary);
        BotLog.debug(primary.nickname(), "reconnected, session re-attached");
    }

    private static void tickReconnects(BotManager manager) {
        if (manager.reconnectAt.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> entry : manager.reconnectAt.entrySet()) {
            if (now < entry.getValue()) continue;
            manager.reconnectAt.remove(entry.getKey());
            BotAccount account = BotAccountStore.find(entry.getKey());
            if (account != null && manager.find(account.nickname) == null && manager.resolveServerData() != null) manager.start(account, false);
        }
    }

    private static boolean hasAutoJoin() {
        for (BotAccount a : BotAccountStore.all()) if (a.autoJoin) return true;
        return false;
    }

    private static void tickAutoJoin(BotManager manager, Minecraft mc) {
        BotSession primary = manager.primary();
        if (primary == null || primary.player() == null || System.currentTimeMillis() - primary.connectStartedAt() < 0) return;
        for (BotAccount account : BotAccountStore.all()) {
            if (!account.autoJoin || autoJoined.contains(account.nickname.toLowerCase())) continue;
            autoJoined.add(account.nickname.toLowerCase());
            if (manager.find(account.nickname) == null) manager.start(account, false);
        }
    }
}
