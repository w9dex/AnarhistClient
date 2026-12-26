package dev.mixin.optimization.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.optimization.ClientBrains;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.attribute.AmbientParticle;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AmbientParticle.class)
public abstract class AmbientChanceMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void ruhtles$trackHighest(ParticleOptions particle, float probability, CallbackInfo ci) {
        ClientBrains.particleChance(probability);
    }

    @ModifyExpressionValue(method = "canSpawn", at = @At(value = "FIELD", target = "Lnet/minecraft/world/attribute/AmbientParticle;probability:F", opcode = Opcodes.GETFIELD))
    private float ruhtles$alreadyRolled(float probability) {
        float highest = ClientBrains.highestParticleChance();
        return highest > 0 ? probability / highest : probability;
    }
}
