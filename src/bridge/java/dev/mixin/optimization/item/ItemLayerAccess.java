package dev.mixin.optimization.item;

import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Supplier;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface ItemLayerAccess {
    @Accessor("itemTransform")
    ItemTransform ruhtles$itemTransform();

    @Accessor("localTransform")
    Matrix4f ruhtles$localTransform();

    @Accessor("extents")
    Supplier<Vector3fc[]> ruhtles$extents();
}
