package dev.mixin.bots;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.features.bots.BotManager;
import dev.features.bots.BotSession;
import net.minecraft.network.PacketListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Packets handed to the game thread (PacketUtils.ensureRunningOnSameThread) are handled here; a packet of a
 * background session is handled with that session swapped in (Britva PacketUtils enter/exitPacketListenerContext).
 */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public abstract class BotPacketProcessorMixin {
    @Shadow @Final private PacketListener listener;

    @WrapMethod(method = "handle")
    private void ruhtles$handleInSession(Operation<Void> original) {
        BotManager manager = BotManager.get();
        BotSession session = manager.sessionOf(listener);
        if (session == null || session == manager.controlled()) {
            original.call();
            return;
        }
        manager.runAs(session, original::call);
    }
}
