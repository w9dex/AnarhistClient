package dev.features.combat.aura;

import dev.core.event.packet.PacketEvent;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.game.rotation.Rotation;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.jspecify.annotations.Nullable;

public final class SentRotation {
    private static final SentRotation INSTANCE = new SentRotation();

    private volatile @Nullable Rotation last;
    private volatile @Nullable Rotation previous;

    private SentRotation() {
    }

    public static SentRotation get() {
        return INSTANCE;
    }

    public static @Nullable Rotation last() {
        return INSTANCE.last;
    }

    public static @Nullable Rotation previous() {
        return INSTANCE.previous;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onSend(PacketEvent.Send event) {
        if (event.isCancelled() || !(event.packet instanceof ServerboundMovePlayerPacket move) || !move.hasRotation()) return;
        Rotation now = new Rotation(move.getYRot(0), move.getXRot(0));
        previous = last;
        last = now;
    }

    public static void reset() {
        INSTANCE.last = null;
        INSTANCE.previous = null;
    }
}
