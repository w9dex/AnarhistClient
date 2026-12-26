package dev.features.bots;

import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * One account connected to the server: the main account or a bot. While a session is in the background its world,
 * player, game mode, camera, screen, chat and boss bars live here; the controlled session keeps them in Minecraft.
 */
public final class BotSession {
    /** View distance asked by background sessions so they cost little. */
    public static int backgroundViewDistance = 2;

    private final String nickname;
    private final String password;
    private final User user;
    private volatile @Nullable Connection connection;
    private @Nullable ServerData serverData;
    private @Nullable ClientPacketListener packetListener;
    @Nullable ClientLevel level;
    @Nullable LocalPlayer player;
    @Nullable MultiPlayerGameMode gameMode;
    @Nullable Entity camera;
    @Nullable Screen screen;
    @Nullable ChatComponent chat;
    @Nullable BossHealthOverlay bossOverlay;
    boolean controlled;
    boolean primary;
    boolean controlSwitchPending;
    boolean passwordSent;
    /** Britva "за мной": walk after the controlled player while in the background. */
    public boolean follow;

    /** Starts or stops "за мной": Baritone FollowProcess when Baritone is loaded, plain walking otherwise. */
    public void setFollow(boolean on) {
        follow = on;
        if (BotBaritone.available()) BotBaritone.follow(this, on);
    }
    long playerReadyAt;
    long connectStartedAt;
    int processedPackets;

    public BotSession(String nickname, String password) {
        this.nickname = nickname;
        this.password = password == null ? "" : password;
        User main = Minecraft.getInstance().getUser();
        this.user = new User(nickname, UUIDUtil.createOfflinePlayerUUID(nickname), main.getAccessToken(), main.getXuid(), main.getClientId());
    }

    /** Wraps the account that is already playing; it keeps the launcher user. */
    BotSession(User user) {
        this.nickname = user.getName();
        this.password = "";
        this.user = user;
        this.primary = true;
    }

    public String nickname() {
        return nickname;
    }

    public String password() {
        return password;
    }

    public User user() {
        return user;
    }

    public boolean isPrimary() {
        return primary;
    }

    public boolean isControlled() {
        return controlled;
    }

    public @Nullable ServerData serverData() {
        if (packetListener != null && packetListener.getServerData() != null) return packetListener.getServerData();
        return serverData;
    }

    void setServerData(@Nullable ServerData serverData) {
        this.serverData = serverData;
    }

    public @Nullable ClientPacketListener packetListener() {
        return packetListener;
    }

    void setPacketListener(@Nullable ClientPacketListener packetListener) {
        this.packetListener = packetListener;
    }

    public @Nullable Connection connection() {
        return packetListener != null ? packetListener.getConnection() : connection;
    }

    public void setConnection(@Nullable Connection connection) {
        this.connection = connection;
    }

    public boolean isConnected() {
        Connection c = connection();
        return c != null && c.isConnected();
    }

    /** The live player: Minecraft's while controlled, the stored one otherwise. */
    public @Nullable LocalPlayer player() {
        return controlled ? BotContext.foregroundPlayer() : player;
    }

    public @Nullable ClientLevel level() {
        return controlled ? BotContext.foregroundLevel() : level;
    }

    public @Nullable MultiPlayerGameMode gameMode() {
        return controlled ? BotContext.foregroundGameMode() : gameMode;
    }

    public @Nullable LocalPlayer rawPlayer() {
        return player;
    }

    public @Nullable ClientLevel rawLevel() {
        return level;
    }

    public @Nullable MultiPlayerGameMode rawGameMode() {
        return gameMode;
    }

    public @Nullable ChatComponent chat() {
        return chat;
    }

    public boolean isInGame() {
        return player() != null && level() != null && gameMode() != null;
    }

    public long connectStartedAt() {
        return connectStartedAt;
    }

    void markConnectStarted() {
        connectStartedAt = System.currentTimeMillis();
    }

    public String status() {
        if (controlled) return "controlled";
        if (isInGame()) return "online";
        if (isConnected()) return "joining";
        return connection() == null ? "connecting" : "offline";
    }

    /** Sends a chat line or a /command as this account. */
    public void sendChatOrCommand(String text) {
        ClientPacketListener listener = packetListener;
        if (listener == null || !isConnected()) {
            BotLog.say(nickname + " is not online");
            return;
        }
        BotManager.get().runAs(this, () -> {
            if (text.startsWith("/")) listener.sendCommand(text.substring(1));
            else listener.sendChat(text);
        });
    }

    /** Tells the server the view distance this session needs: full when controlled, tiny in the background. */
    public void sendClientInformation() {
        Connection c = connection();
        if (c == null || !c.isConnected()) return;
        try {
            c.send(new ServerboundClientInformationPacket(BotManager.get().clientInformation(this)));
        } catch (RuntimeException e) {
            BotLog.debug(nickname, "view distance not sent: " + e);
        }
    }

    void stop() {
        if (follow) setFollow(false);
        Connection c = connection();
        if (c != null) {
            BotManager.get().unregister(c);
            if (c.isConnected()) c.disconnect(Component.literal("Bot stopped"));
        }
        connection = null;
        packetListener = null;
        level = null;
        player = null;
        gameMode = null;
        camera = null;
        screen = null;
        controlled = false;
    }

    static Optional<String> nonEmpty(String s) {
        return s == null || s.isEmpty() ? Optional.empty() : Optional.of(s);
    }
}
