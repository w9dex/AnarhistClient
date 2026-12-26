package dev.mixin.optimization.item;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.features.misc.Optimization;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;

@Mixin(ItemStackRenderState.class)
public abstract class ItemBoundsMixin {
    @Unique
    private static final int KEPT = 4096;
    @Unique
    private static final Map<Supplier<Vector3fc[]>, Object[]> ruhtles$bounds = new IdentityHashMap<>();

    @Shadow
    private int activeLayerCount;
    @Shadow
    private ItemStackRenderState.LayerRenderState[] layers;

    @WrapMethod(method = "getModelBoundingBox")
    private AABB ruhtles$sharedBounds(Operation<AABB> original) {
        if (activeLayerCount != 1 || !Optimization.running()) return original.call();
        ItemLayerAccess layer = (ItemLayerAccess) layers[0];
        if ((layer.ruhtles$localTransform().properties() & Matrix4fc.PROPERTY_IDENTITY) == 0) return original.call();
        Supplier<Vector3fc[]> extents = layer.ruhtles$extents();
        ItemTransform transform = layer.ruhtles$itemTransform();
        synchronized (ruhtles$bounds) {
            Object[] known = ruhtles$bounds.get(extents);
            if (known != null && known[0] == transform) return (AABB) known[1];
        }
        AABB bounds = original.call();
        synchronized (ruhtles$bounds) {
            if (ruhtles$bounds.size() > KEPT) ruhtles$bounds.clear();
            ruhtles$bounds.put(extents, new Object[] { transform, bounds });
        }
        return bounds;
    }
}
