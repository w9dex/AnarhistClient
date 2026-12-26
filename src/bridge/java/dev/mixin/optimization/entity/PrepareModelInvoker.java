package dev.mixin.optimization.entity;

import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ModelFeatureRenderer.class)
public interface PrepareModelInvoker {
    @Invoker("prepareModel")
    void ruhtles$prepare(ModelFeatureRenderer.Submit<?> submit);
}
