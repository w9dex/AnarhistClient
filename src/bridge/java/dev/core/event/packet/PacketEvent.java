package dev.core.event.packet;

import dev.core.event.Cancellable;
import net.minecraft.network.protocol.Packet;

public class PacketEvent extends Cancellable {
    public final Packet<?> packet;

    private PacketEvent(Packet<?> packet) {
        this.packet = packet;
    }

    public static class Send extends PacketEvent {
        public Send(Packet<?> packet) {
            super(packet);
        }
    }

    public static class Receive extends PacketEvent {
        public Receive(Packet<?> packet) {
            super(packet);
        }
    }
}
