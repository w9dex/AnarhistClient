package dev.mixin.optimization.map;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.optimization.MapAtlases;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.resources.MapTextureManager$MapInstance")
public abstract class MapInstanceMixin {
    @Shadow
    @Final
    private DynamicTexture texture;
    @Shadow
    private boolean requiresUpload;

    @Unique
    private int ruhtles$mapId;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ruhtles$rememberId(MapTextureManager manager, int id, MapItemSavedData data, CallbackInfo ci) {
        ruhtles$mapId = id;
    }

    @Inject(method = "updateTextureIfNeeded", at = @At("HEAD"))
    private void ruhtles$fillNewSlot(CallbackInfo ci) {
        int slot = MapAtlases.slot(ruhtles$mapId);
        if (slot >= 0 && !MapAtlases.filled(slot)) requiresUpload = true;
    }

    @Inject(method = "updateTextureIfNeeded", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V", shift = At.Shift.AFTER))
    private void ruhtles$copyIntoAtlas(CallbackInfo ci) {
        int slot = MapAtlases.slot(ruhtles$mapId);
        if (slot < 0) return;
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(MapAtlases.texture(slot), texture.getPixels(), 0, 0, MapAtlases.x(slot), MapAtlases.y(slot));
        MapAtlases.filled(slot, true);
    }
}
