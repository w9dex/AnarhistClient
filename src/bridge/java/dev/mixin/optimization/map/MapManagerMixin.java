package dev.mixin.optimization.map;

import dev.features.misc.Optimization;
import dev.optimization.MapAtlases;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MapTextureManager.class)
public abstract class MapManagerMixin {
    @Inject(method = "resetData", at = @At("RETURN"))
    private void ruhtles$forgetAtlases(CallbackInfo ci) {
        MapAtlases.reset();
    }

    @Inject(method = "getOrCreateMapInstance", at = @At("HEAD"))
    private void ruhtles$claimSlot(MapId id, MapItemSavedData data, CallbackInfoReturnable<?> cir) {
        if (Optimization.running()) MapAtlases.claim(id.id());
    }
}
