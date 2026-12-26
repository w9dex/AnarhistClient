package dev.features.multi;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.configuration.*;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.game.GameProtocols;

import java.util.List;

final class BotConfigurationListener implements ClientConfigurationPacketListener {
    private final BotConnection bot;
    private final Connection connection;

    BotConfigurationListener(BotConnection bot, Connection connection) {
        this.bot = bot;
        this.connection = connection;
    }

    @Override
    public void handleConfigurationFinished(ClientboundFinishConfigurationPacket packet) {
        connection.send(ServerboundFinishConfigurationPacket.INSTANCE);
        var registryAccess = net.minecraft.client.Minecraft.getInstance().getConnection().registryAccess();
        connection.setupInboundProtocol(
            GameProtocols.CLIENTBOUND_TEMPLATE.bind(
                net.minecraft.network.RegistryFriendlyByteBuf.decorator(registryAccess)),
            new BotPlayListener(bot, connection)
        );
        bot.onConfigurationFinished(connection);
    }

    @Override
    public void handleRegistryData(ClientboundRegistryDataPacket packet) {
    }

    @Override
    public void handleEnabledFeatures(ClientboundUpdateEnabledFeaturesPacket packet) {
    }

    @Override
    public void handleSelectKnownPacks(ClientboundSelectKnownPacks packet) {
        connection.send(new ServerboundSelectKnownPacks(List.of()));
    }

    @Override
    public void handleResetChat(ClientboundResetChatPacket packet) {
    }

    @Override
    public void handleCodeOfConduct(ClientboundCodeOfConductPacket packet) {
        connection.send(ServerboundAcceptCodeOfConductPacket.INSTANCE);
    }

    @Override
    public void handleKeepAlive(ClientboundKeepAlivePacket packet) {
        connection.send(new ServerboundKeepAlivePacket(packet.getId()));
    }

    @Override
    public void handlePing(ClientboundPingPacket packet) {
        connection.send(new ServerboundPongPacket(packet.getId()));
    }

    @Override
    public void handleCustomPayload(ClientboundCustomPayloadPacket packet) {
    }

    @Override
    public void handleDisconnect(ClientboundDisconnectPacket packet) {
        bot.onDisconnect(packet.reason().getString());
    }

    @Override
    public void handleResourcePackPush(ClientboundResourcePackPushPacket packet) {
        connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
        connection.send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
    }

    @Override
    public void handleResourcePackPop(ClientboundResourcePackPopPacket packet) {
    }

    @Override
    public void handlePostEffects(ClientboundPostEffectsPacket packet) {
    }

    @Override
    public void handleUpdateTags(ClientboundUpdateTagsPacket packet) {
    }

    @Override
    public void handleStoreCookie(ClientboundStoreCookiePacket packet) {
    }

    @Override
    public void handleTransfer(ClientboundTransferPacket packet) {
        bot.onDisconnect("Transfer requested");
    }

    @Override
    public void handleCustomReportDetails(ClientboundCustomReportDetailsPacket packet) {
    }

    @Override
    public void handleServerLinks(ClientboundServerLinksPacket packet) {
    }

    @Override
    public void handleClearDialog(ClientboundClearDialogPacket packet) {
    }

    @Override
    public void handleShowDialog(ClientboundShowDialogPacket packet) {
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
