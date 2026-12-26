package dev.mixin.bots;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.features.bots.BotManager;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Light updates of a background bot's chunks are dropped instead of re-meshing your view (see BotLevelUpdatesMixin). */
@Mixin(ClientChunkCache.class)
public abstract class BotChunkLightMixin {
    @Shadow @Final ClientLevel level;

    @WrapOperation(method = "onLightUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;setSectionDirty(III)V"))
    private void ruhtles$lightDirty(LevelExtractor extractor, int x, int y, int z, Operation<Void> original) {
        if (!BotManager.get().isBackgroundLevel(level)) original.call(extractor, x, y, z);
    }
}
