package dev.features.multi;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.util.UUID;

public final class BotConnection {
    static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/multi");

    public final String name;
    public final UUID uuid;

    volatile @Nullable Connection connection;
    volatile State state = State.IDLE;
    volatile @Nullable String disconnectReason;

    public volatile float health = 20;
    public volatile int food = 20;
    public volatile double x, y, z;
    public volatile float yaw, pitch;
    public volatile int entityId = -1;
    public volatile int ping;
    public volatile long lastKeepAlive;
    public final ItemStack[] hotbar = new ItemStack[9];

    public enum State { IDLE, CONNECTING, LOGIN, CONFIGURATION, PLAY, DISCONNECTED }

    public BotConnection(String name) {
        this.name = name;
        this.uuid = UUIDUtil.createOfflinePlayerUUID(name);
        for (int i = 0; i < hotbar.length; i++) hotbar[i] = ItemStack.EMPTY;
    }

    public State state() {
        return state;
    }

    public @Nullable String disconnectReason() {
        return disconnectReason;
    }

    public boolean isOnline() {
        return state == State.PLAY && connection != null && connection.isConnected();
    }

    public void connect(ServerAddress address) {
        if (state == State.CONNECTING || state == State.LOGIN || state == State.CONFIGURATION || state == State.PLAY) return;
        state = State.CONNECTING;
        disconnectReason = null;
        health = 20;
        food = 20;
        entityId = -1;

        Thread.ofVirtual().name("bot-" + name).start(() -> {
            try {
                InetSocketAddress resolved = new InetSocketAddress(address.getHost(), address.getPort());
                EventLoopGroupHolder group = EventLoopGroupHolder.remote(false);
                Connection conn = Connection.connectToServer(resolved, group, null);
                this.connection = conn;
                state = State.LOGIN;
                conn.initiateServerboundPlayConnection(address.getHost(), address.getPort(), new BotLoginListener(this, conn));
            } catch (Exception e) {
                LOGGER.warn("Bot {} failed to connect: {}", name, e.getMessage());
                state = State.DISCONNECTED;
                disconnectReason = e.getMessage();
            }
        });
    }

    public void disconnect() {
        state = State.DISCONNECTED;
        Connection conn = this.connection;
        if (conn != null) {
            try {
                if (conn.isConnected()) conn.disconnect(Component.literal("Disconnected"));
            } catch (Exception ignored) {}
        }
        this.connection = null;
    }

    public void sendPacket(Packet<?> packet) {
        Connection conn = this.connection;
        if (conn != null && conn.isConnected()) {
            conn.send(packet);
        }
    }

    public void sendChat(String message) {
        if (!isOnline()) return;
        if (message.startsWith("/")) {
            sendPacket(new net.minecraft.network.protocol.game.ServerboundChatCommandPacket(message.substring(1)));
        } else {
            sendPacket(new net.minecraft.network.protocol.game.ServerboundChatPacket(
                message, java.time.Instant.now(), 0L,
                java.util.Optional.empty(),
                new net.minecraft.network.chat.LastSeenMessages.Update(0, new java.util.BitSet(),
                    net.minecraft.network.chat.LastSeenMessages.Update.IGNORE_CHECKSUM)
            ));
        }
    }

    public void tick() {
        Connection conn = this.connection;
        if (conn == null) return;
        if (!conn.isConnected()) {
            if (state != State.DISCONNECTED) {
                state = State.DISCONNECTED;
                if (disconnectReason == null) disconnectReason = "Connection lost";
            }
            return;
        }
        try {
            conn.tick();
        } catch (Exception e) {
            LOGGER.debug("Bot {} tick error: {}", name, e.getMessage());
        }
    }

    void onLoginSuccess() {
        state = State.CONFIGURATION;
    }

    void onConfigurationFinished(Connection conn) {
        state = State.PLAY;
        lastKeepAlive = System.currentTimeMillis();
    }

    void onGameLogin(int playerId) {
        this.entityId = playerId;
        state = State.PLAY;
    }

    void onDisconnect(String reason) {
        state = State.DISCONNECTED;
        disconnectReason = reason;
        this.connection = null;
    }

    void onPosition(int teleportId, double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        sendPacket(new ServerboundAcceptTeleportationPacket(teleportId, x, y, z, yaw, pitch));
    }

    void onHealth(float health, int food) {
        this.health = health;
        this.food = food;
        if (health <= 0) {
            sendPacket(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(
                net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        }
    }

    void onKeepAlive(long id) {
        long now = System.currentTimeMillis();
        ping = (int) (now - lastKeepAlive);
        lastKeepAlive = now;
        sendPacket(new ServerboundKeepAlivePacket(id));
    }

    public static @Nullable ServerAddress currentServer() {
        Minecraft mc = Minecraft.getInstance();
        var server = mc.getCurrentServer();
        if (server == null) return null;
        return ServerAddress.parseString(server.ip);
    }
}
