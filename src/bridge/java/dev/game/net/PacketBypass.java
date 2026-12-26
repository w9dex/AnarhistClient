package dev.game.net;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import org.slf4j.Logger;

public final class PacketBypass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);

    private PacketBypass() {
    }

    public static boolean active() {
        return ACTIVE.get();
    }

    public static void send(Packet<?> packet) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        ACTIVE.set(true);
        try {
            connection.getConnection().send(packet);
        } finally {
            ACTIVE.set(false);
        }
    }

    public static boolean inGame() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return false;
        PacketListener listener = connection.getConnection().getPacketListener();
        return listener instanceof ClientGamePacketListener;
    }

    @SuppressWarnings("unchecked")
    public static void handle(Packet<?> packet) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        PacketListener listener = connection.getConnection().getPacketListener();
        if (listener == null) return;
        ACTIVE.set(true);
        try {
            ((Packet<PacketListener>) packet).handle(listener);
        } catch (RuntimeException e) {
            LOGGER.debug("Dropped a held packet {}", packet.type(), e);
        } finally {
            ACTIVE.set(false);
        }
    }
}
