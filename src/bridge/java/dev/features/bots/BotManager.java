package dev.features.bots;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.features.bots.net.BotConnector;
import dev.features.bots.store.BotAccount;
import dev.features.bots.store.BotAccountStore;
import dev.mixin.bots.BotCommonListenerAccessor;
import dev.mixin.client.MinecraftUserAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.server.level.ClientInformation;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Registry of the running sessions (main account + bots): starting, stopping, disconnects and reconnects.
 * Ticking lives in {@link BotTicker}, the control swap in {@link BotControl}, the context swap in {@link BotContext}.
 */
public final class BotManager {
    private static final BotManager INSTANCE = new BotManager();
    static final long RECONNECT_DELAY_MILLIS = 5000L;

    private final List<BotSession> sessions = new CopyOnWriteArrayList<>();
    private final Map<Connection, BotSession> byConnection = new ConcurrentHashMap<>();
    final Map<String, Long> reconnectAt = new ConcurrentHashMap<>();
    private @Nullable BotSession controlled;
    private @Nullable User launcherUser;
    private volatile @Nullable ServerData lastServer;

    private BotManager() {
    }

    public static BotManager get() {
        return INSTANCE;
    }

    public static void install() {
        Ruhtles.EVENT_BUS.subscribe(INSTANCE);
        dev.features.bots.ui.BotChatTabs.install();
        BotBaritone.install();
        BotModules.install();
        BotSwapFade.install();
    }

    public List<BotSession> sessions() {
        return sessions;
    }

    public @Nullable BotSession controlled() {
        return controlled;
    }

    void setControlled(@Nullable BotSession session) {
        controlled = session;
    }

    public @Nullable BotSession primary() {
        for (BotSession s : sessions) if (s.isPrimary()) return s;
        return null;
    }

    public @Nullable BotSession find(String nickname) {
        for (BotSession s : sessions) if (s.nickname().equalsIgnoreCase(nickname)) return s;
        return null;
    }

    public boolean hasBots() {
        for (BotSession s : sessions) if (!s.isPrimary()) return true;
        return false;
    }

    public @Nullable ServerData lastServer() {
        return lastServer;
    }

    // ---- connections ----

    public void register(Connection connection, BotSession session) {
        byConnection.put(connection, session);
    }

    void unregister(Connection connection) {
        byConnection.remove(connection);
    }

    public @Nullable BotSession sessionOf(Connection connection) {
        return byConnection.isEmpty() ? null : byConnection.get(connection);
    }

    public @Nullable BotSession sessionOf(PacketListener listener) {
        if (byConnection.isEmpty()) return null;
        if (listener instanceof ClientCommonPacketListenerImpl common) return byConnection.get(((BotCommonListenerAccessor) common).ruhtles$botConnection());
        return null;
    }

    /** A connection that belongs to a session which is not the one on screen. */
    public boolean isBackground(Connection connection) {
        BotSession s = sessionOf(connection);
        return s != null && s != controlled;
    }

    /** A bot's level that is not the one on screen (its render notifications must not reach your renderer). */
    public boolean isBackgroundLevel(net.minecraft.client.multiplayer.ClientLevel level) {
        if (sessions.isEmpty() || level == null) return false;
        net.minecraft.client.multiplayer.ClientLevel visible = BotContext.swapped() ? BotContext.foregroundLevel() : Minecraft.getInstance().level;
        if (level == visible) return false;
        for (BotSession s : sessions) if (s != controlled && s.rawLevel() == level) return true;
        return false;
    }

    public boolean isBackground(PacketListener listener) {
        if (listener instanceof dev.features.bots.net.BotLoginListener) return true;
        BotSession s = sessionOf(listener);
        return s != null && s != controlled;
    }

    // ---- context ----

    /** Runs code with the session swapped in (no swap for the controlled session). */
    public void runAs(@Nullable BotSession session, Runnable action) {
        if (session == null || session == controlled || session == BotContext.current()) {
            action.run();
            return;
        }
        BotContext.Snapshot snapshot = BotContext.enter(session);
        try {
            action.run();
        } finally {
            BotContext.restore(snapshot);
        }
    }

    // ---- server / client information ----

    public @Nullable ServerData resolveServerData() {
        ServerData server = null;
        try {
            BotSession primary = primary();
            if (primary != null && primary.isConnected()) server = primary.serverData();
            if (server == null && controlled != null && controlled.isConnected()) server = controlled.serverData();
            if (server == null && !BotContext.swapped()) server = Minecraft.getInstance().getCurrentServer();
            if (server == null) for (BotSession s : sessions) if (s.isConnected() && s.serverData() != null) {
                server = s.serverData();
                break;
            }
        } catch (RuntimeException ignored) {
        }
        if (server != null) lastServer = server;
        return server;
    }

    public ClientInformation clientInformation(BotSession session) {
        ClientInformation base = Minecraft.getInstance().options.buildPlayerInformation();
        if (session == null || session.isControlled()) return base;
        return new ClientInformation(base.language(), BotSession.backgroundViewDistance, base.chatVisibility(), base.chatColors(),
            base.modelCustomisation(), base.mainHand(), base.textFilteringEnabled(), base.allowsListing(), base.particleStatus());
    }

    // ---- main account ----

    /** Registers the account that is playing right now as the primary session (Britva ensureControlledSession). */
    public @Nullable BotSession ensurePrimary() {
        BotSession primary = primary();
        if (primary != null) return primary;
        Minecraft mc = Minecraft.getInstance();
        if (BotContext.swapped() || mc.player == null || mc.getConnection() == null) return null;
        BotSession session = new BotSession(mc.getUser());
        session.controlled = true;
        session.setPacketListener(mc.getConnection());
        session.setConnection(mc.getConnection().getConnection());
        session.setServerData(mc.getCurrentServer());
        register(session.connection(), session);
        sessions.add(0, session);
        controlled = session;
        launcherUser = mc.getUser();
        resolveServerData();
        return session;
    }

    // ---- start / stop ----

    public boolean start(BotAccount account, boolean takeControl) {
        Minecraft mc = Minecraft.getInstance();
        if (find(account.nickname) != null) {
            BotLog.say(account.nickname + " is already running");
            return false;
        }
        if (ensurePrimary() == null) {
            BotLog.say("Join a server first: bots connect together with the main account");
            return false;
        }
        ServerData server = resolveServerData();
        if (server == null) {
            BotLog.say("Join a server first: bots connect together with the main account");
            return false;
        }
        BotSession session = new BotSession(account.nickname, account.password);
        session.setServerData(server);
        session.chat = new ChatComponent(mc);
        session.bossOverlay = new BossHealthOverlay(mc);
        session.controlSwitchPending = takeControl;
        session.markConnectStarted();
        sessions.add(session);
        reconnectAt.remove(account.nickname.toLowerCase());
        BotModules.refresh();
        BotConnector.connect(session, server.ip);
        BotLog.say(account.nickname + " is connecting" + (takeControl ? ", control switches when it is in" : ""));
        return true;
    }

    /** Stops a bot. The controlled bot hands control back to the main account first. */
    public void stop(BotSession session, boolean announce) {
        if (session == null) return;
        if (session.isPrimary()) {
            BotLog.say("The main session cannot be stopped, leave the server instead");
            return;
        }
        if (session == controlled) {
            BotSession primary = primary();
            if (primary == null || !BotControl.apply(primary)) {
                BotLog.say("Could not return to the main account");
                return;
            }
        }
        reconnectAt.remove(session.nickname().toLowerCase());
        session.stop();
        sessions.remove(session);
        BotModules.refresh();
        if (announce) BotLog.say(session.nickname() + " disconnected");
    }

    public void stopAllBots() {
        for (BotSession s : new ArrayList<>(sessions)) if (!s.isPrimary()) stop(s, false);
    }

    /** Everything is dropped when the main client leaves the server. */
    public void disconnectAll() {
        Minecraft mc = Minecraft.getInstance();
        for (BotSession s : new ArrayList<>(sessions)) if (s != controlled) s.stop();
        sessions.clear();
        byConnection.clear();
        reconnectAt.clear();
        BotTicker.reset();
        controlled = null;
        BotModules.refresh();
        if (launcherUser != null) {
            ((MinecraftUserAccessor) mc).ruhtles$setUser(launcherUser);
            launcherUser = null;
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (BotContext.swapped() || sessions.isEmpty()) return;
        BotSession wasControlled = controlled;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.level == null) disconnectAll();
        });
        dev.lib.Trace.log("bots", "left the server as " + (wasControlled == null ? "?" : wasControlled.nickname()) + ", bots stop");
    }

    // ---- disconnects ----

    /** Login-phase drop of a bot (no game listener yet). */
    public void onLoginDisconnected(BotSession session, String reason) {
        Minecraft.getInstance().execute(() -> {
            if (!sessions.contains(session)) return;
            BotLog.say(session.nickname() + " disconnected: " + reason);
            scheduleReconnect(session);
            session.stop();
            sessions.remove(session);
        });
    }

    /**
     * ClientCommonPacketListenerImpl.onDisconnect of a session that is not the plain main game. Returns true when the
     * vanilla disconnect (which would close the world on screen) must not run.
     */
    public boolean handleDisconnect(ClientCommonPacketListenerImpl listener, DisconnectionDetails details) {
        BotSession session = sessionOf(listener);
        if (session == null) return false;
        if (session == controlled && session.isPrimary()) return false;
        String reason = details.reason().getString();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (!sessions.contains(session)) return;
            if (session == controlled) {
                BotSession primary = primary();
                if (primary != null && primary.isConnected() && primary.rawPlayer() != null) BotControl.apply(primary);
            }
            if (session.isPrimary()) {
                BotLog.say("Main account " + session.nickname() + " was kicked: " + reason + ". Rejoin the server to get it back");
            } else {
                BotLog.say(session.nickname() + " was kicked: " + reason);
                scheduleReconnect(session);
            }
            session.stop();
            sessions.remove(session);
            if (session == controlled) {
                controlled = null;
                mc.disconnectFromWorld(details.reason());
            }
        });
        return true;
    }

    private void scheduleReconnect(BotSession session) {
        if (session.isPrimary()) return;
        BotAccount account = BotAccountStore.find(session.nickname());
        if (account == null || !account.autoJoin) return;
        reconnectAt.put(session.nickname().toLowerCase(), System.currentTimeMillis() + RECONNECT_DELAY_MILLIS);
        BotLog.say(session.nickname() + " reconnects in " + RECONNECT_DELAY_MILLIS / 1000 + " s");
    }

    // ---- chat ----

    public void say(@Nullable BotSession session, String text) {
        if (session == null || text == null || text.isBlank()) return;
        ClientPacketListener listener = session.isControlled() ? Minecraft.getInstance().getConnection() : session.packetListener();
        if (listener == null || session.player() == null) {
            BotLog.say(session.nickname() + " is not in game yet");
            return;
        }
        if (session.isControlled()) {
            if (text.startsWith("/")) listener.sendCommand(text.substring(1));
            else listener.sendChat(text);
        } else {
            session.sendChatOrCommand(text);
        }
    }

    public int sayAll(String text) {
        int count = 0;
        for (BotSession s : sessions) if (!s.isPrimary() && s.player() != null) {
            say(s, text);
            count++;
        }
        return count;
    }
}
