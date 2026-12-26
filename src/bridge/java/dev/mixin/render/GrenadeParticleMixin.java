package dev.mixin.render;

import dev.features.pizza.visuals.GrenadeHelper;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class GrenadeParticleMixin {
    @Inject(method = "handleParticleEvent", at = @At("TAIL"))
    private void particles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        GrenadeHelper.particles(packet);
        dev.features.pizza.logic.CherryCombat.particle(packet);
    }
}
