package dev.mixin.optimization.map;

import com.llamalad7.mixinextras.sugar.Local;
import dev.optimization.MapAtlases;
import dev.optimization.MapSlot;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MapRenderer.class)
public abstract class MapRendererMixin {
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void ruhtles$pointAtAtlas(MapId mapId, MapItemSavedData data, MapRenderState state, CallbackInfo ci) {
        int slot = MapAtlases.drawable(mapId.id());
        ((MapSlot) state).ruhtles$slot(slot);
        if (slot >= 0) state.texture = MapAtlases.id(slot);
    }

    @ModifyArg(method = "render", index = 2, at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitCustomGeometry(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;Lnet/minecraft/client/renderer/SubmitNodeCollector$CustomGeometryRenderer;)V"))
    private SubmitNodeCollector.CustomGeometryRenderer ruhtles$atlasQuad(SubmitNodeCollector.CustomGeometryRenderer vanilla,
                                                                        @Local(argsOnly = true) MapRenderState state, @Local(argsOnly = true) int light) {
        int slot = ((MapSlot) state).ruhtles$slot();
        if (slot < 0 || !MapAtlases.id(slot).equals(state.texture)) return vanilla;
        float u0 = (float) MapAtlases.x(slot) / MapAtlases.SIZE;
        float u1 = (float) (MapAtlases.x(slot) + MapAtlases.MAP) / MapAtlases.SIZE;
        float v0 = (float) MapAtlases.y(slot) / MapAtlases.SIZE;
        float v1 = (float) (MapAtlases.y(slot) + MapAtlases.MAP) / MapAtlases.SIZE;
        float edge = MapAtlases.MAP;
        return (pose, buffer) -> {
            buffer.addVertex(pose, 0.0F, edge, -0.01F).setColor(-1).setUv(u0, v1).setLight(light);
            buffer.addVertex(pose, edge, edge, -0.01F).setColor(-1).setUv(u1, v1).setLight(light);
            buffer.addVertex(pose, edge, 0.0F, -0.01F).setColor(-1).setUv(u1, v0).setLight(light);
            buffer.addVertex(pose, 0.0F, 0.0F, -0.01F).setColor(-1).setUv(u0, v0).setLight(light);
        };
    }
}
