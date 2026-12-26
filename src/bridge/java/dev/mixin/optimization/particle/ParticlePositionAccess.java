package dev.mixin.optimization.particle;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Particle.class)
public interface ParticlePositionAccess {
    @Accessor("x")
    double ruhtles$x();

    @Accessor("y")
    double ruhtles$y();

    @Accessor("z")
    double ruhtles$z();
}
