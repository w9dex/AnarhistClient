package dev.mixin.optimization.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.features.misc.Optimization;
import net.minecraft.client.particle.SingleQuadParticle;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SingleQuadParticle.class)
public abstract class ParticleFacingMixin {
    @Unique
    private static final Quaternionf ruhtles$facing = new Quaternionf();

    @WrapOperation(method = "extract", at = @At(value = "NEW", target = "()Lorg/joml/Quaternionf;"))
    private Quaternionf ruhtles$sharedFacing(Operation<Quaternionf> original) {
        return Optimization.running() && RenderSystem.isOnRenderThread() ? ruhtles$facing.identity() : original.call();
    }
}
