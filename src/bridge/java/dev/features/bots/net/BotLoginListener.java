package dev.features.bots.net;

import dev.features.bots.BotLog;
import dev.features.bots.BotManager;
import dev.features.bots.BotSession;
import net.minecraft.client.ClientBrandRetriever;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundHelloPacket;
import net.minecraft.network.protocol.login.ClientboundLoginCompressionPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket;
import net.minecraft.network.protocol.login.ServerboundLoginAcknowledgedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.flag.FeatureFlags;

import java.util.HashMap;
import java.util.Map;

/**
 * Login phase of a bot connection (Britva BotLoginPacketListener). Offline only: a server that asks for encryption
 * (online mode) is refused. After login the bot continues with the vanilla configuration listener, like the main
 * account in ClientHandshakePacketListenerImpl.handleLoginFinished.
 */
public final class BotLoginListener implements ClientLoginPacketListener {
    private final BotSession session;
    private final Connection connection;
    private final Map<Identifier, byte[]> cookies = new HashMap<>();

    public BotLoginListener(BotSession session, Connection connection) {
        this.session = session;
        this.connection = connection;
    }

    @Override
    public void handleCompression(ClientboundLoginCompressionPacket packet) {
        BotLog.debug(session.nickname(), "compression " + packet.getCompressionThreshold());
        if (!connection.isMemoryConnection()) connection.setupCompression(packet.getCompressionThreshold(), false);
    }

    @Override
    public void handleDisconnect(ClientboundLoginDisconnectPacket packet) {
        BotLog.say(session.nickname() + " refused at login: " + packet.reason().getString());
        connection.disconnect(packet.reason());
    }

    @Override
    public void handleLoginFinished(ClientboundLoginFinishedPacket packet) {
        BotLog.debug(session.nickname(), "login accepted, configuration phase");
        Minecraft mc = Minecraft.getInstance();
        CommonListenerCookie cookie = new CommonListenerCookie(
            new LevelLoadTracker(),
            packet.gameProfile(),
            mc.getTelemetryManager().createWorldSessionManager(false, null, null, packet.sessionId()),
            ClientRegistryLayer.createRegistryAccess().compositeAccess(),
            FeatureFlags.DEFAULT_FLAGS,
            null,
            session.serverData() != null ? session.serverData() : BotManager.get().resolveServerData(),
            null,
            cookies,
            null,
            Map.of(),
            ServerLinks.EMPTY,
            new HashMap<>(),
            false);
        connection.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, new ClientConfigurationPacketListenerImpl(mc, connection, cookie));
        connection.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
        connection.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
        connection.send(new ServerboundCustomPayloadPacket(new BrandPayload(ClientBrandRetriever.getClientModName())));
        connection.send(new ServerboundClientInformationPacket(BotManager.get().clientInformation(session)));
    }

    @Override
    public void handleHello(ClientboundHelloPacket packet) {
        connection.disconnect(Component.literal("Bot: server requires authentication"));
        BotLog.say(session.nickname() + ": the server is in online mode, an offline bot cannot join");
    }

    @Override
    public void handleRequestCookie(ClientboundCookieRequestPacket packet) {
        connection.send(new ServerboundCookieResponsePacket(packet.key(), cookies.get(packet.key())));
    }

    @Override
    public void handleCustomQuery(ClientboundCustomQueryPacket packet) {
        BotLog.debug(session.nickname(), "proxy query #" + packet.transactionId());
        connection.send(new ServerboundCustomQueryAnswerPacket(packet.transactionId(), null));
    }

    @Override
    public void onDisconnect(DisconnectionDetails details) {
        BotManager.get().onLoginDisconnected(session, details.reason().getString());
    }

    @Override
    public boolean isAcceptingMessages() {
        return connection.isConnected();
    }

    @Override
    public PacketFlow flow() {
        return PacketFlow.CLIENTBOUND;
    }
}
