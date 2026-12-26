package dev.mixin.optimization.particle;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.client.renderer.state.level.QuadParticleRenderState$Storage")
public interface QuadStorageAccess {
    @Accessor("floatValues")
    float[] ruhtles$floats();

    @Accessor("intValues")
    int[] ruhtles$ints();

    @Invoker("count")
    int ruhtles$count();
}
