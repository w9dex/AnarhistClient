package dev.mixin.optimization.particle;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(QuadParticleRenderState.class)
public interface QuadStateAccess {
    @Accessor("particles")
    Map<SingleQuadParticle.Layer, Object> ruhtles$layers();
}
