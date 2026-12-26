package dev.features.bots.net;

import dev.features.bots.BotLog;
import dev.features.bots.BotManager;
import dev.features.bots.BotSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.login.LoginProtocols;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.util.Util;

import java.net.InetSocketAddress;
import java.util.Optional;

/** Opens a bot's own connection the way ConnectScreen does for the main account (Britva BotSession.connect). */
public final class BotConnector {
    private BotConnector() {
    }

    public static void connect(BotSession session, String serverAddress) {
        BotLog.debug(session.nickname(), "resolving " + serverAddress);
        Minecraft mc = Minecraft.getInstance();
        Util.ioPool().execute(() -> {
            try {
                ServerAddress parsed = ServerAddress.parseString(serverAddress);
                Optional<InetSocketAddress> resolved = ServerNameResolver.DEFAULT.resolveAddress(parsed).map(ResolvedServerAddress::asInetSocketAddress);
                if (resolved.isEmpty()) {
                    BotLog.say(session.nickname() + ": cannot resolve " + serverAddress);
                    mc.execute(() -> BotManager.get().stop(session, false));
                    return;
                }
                InetSocketAddress address = resolved.get();
                Connection connection = new Connection(PacketFlow.CLIENTBOUND);
                BotProxy.set(BotProxy.choice(dev.features.bots.store.BotAccountStore.find(session.nickname())));
                try {
                    Connection.connect(address, EventLoopGroupHolder.remote(mc.options.useNativeTransport()), connection).syncUninterruptibly();
                } finally {
                    BotProxy.clear();
                }
                session.setConnection(connection);
                BotManager.get().register(connection, session);
                connection.initiateServerboundPlayConnection(address.getHostName(), address.getPort(), LoginProtocols.SERVERBOUND,
                    LoginProtocols.CLIENTBOUND, new BotLoginListener(session, connection), false);
                connection.send(new ServerboundHelloPacket(session.nickname(), session.user().getProfileId()));
                BotLog.debug(session.nickname(), "handshake and nick sent to " + address);
            } catch (Exception e) {
                BotLog.say(session.nickname() + ": connection failed: " + e.getMessage());
                mc.execute(() -> BotManager.get().stop(session, false));
            }
        });
    }
}
