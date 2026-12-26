package dev.features.multi;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.login.*;

final class BotLoginListener implements ClientLoginPacketListener {
    private final BotConnection bot;
    private final Connection connection;

    BotLoginListener(BotConnection bot, Connection connection) {
        this.bot = bot;
        this.connection = connection;
    }

    @Override
    public void handleHello(ClientboundHelloPacket packet) {
        BotConnection.LOGGER.warn("Bot {} received encryption request — server is online-mode, cannot join without auth", bot.name);
        bot.onDisconnect("Server requires authentication (online-mode)");
        connection.disconnect(net.minecraft.network.chat.Component.literal("Online-mode not supported for bots"));
    }

    @Override
    public void handleLoginFinished(ClientboundLoginFinishedPacket packet) {
        bot.onLoginSuccess();
        connection.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
        connection.setupInboundProtocol(
            ConfigurationProtocols.CLIENTBOUND_TEMPLATE.bind(net.minecraft.network.FriendlyByteBuf::new),
            new BotConfigurationListener(bot, connection)
        );
    }

    @Override
    public void handleDisconnect(ClientboundLoginDisconnectPacket packet) {
        bot.onDisconnect(packet.reason().getString());
    }

    @Override
    public void handleCompression(ClientboundLoginCompressionPacket packet) {
        connection.setupCompression(packet.getCompressionThreshold(), false);
    }

    @Override
    public void handleCustomQuery(ClientboundCustomQueryPacket packet) {
        connection.send(new ServerboundCustomQueryAnswerPacket(packet.transactionId(), null));
    }

    @Override
    public void handleRequestCookie(ClientboundCookieRequestPacket packet) {
        connection.send(new net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket(packet.key(), null));
    }

    @Override
    public void onDisconnect(DisconnectionDetails details) {
        if (bot.state() != BotConnection.State.DISCONNECTED) {
            bot.onDisconnect(details.reason().getString());
        }
    }

    @Override
    public boolean isAcceptingMessages() {
        return connection.isConnected();
    }

    @Override
    public void fillListenerSpecificCrashDetails(CrashReport report, CrashReportCategory category) {
        category.setDetail("Bot", bot.name);
    }
}
