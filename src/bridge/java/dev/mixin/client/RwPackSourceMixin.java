package dev.mixin.client;

import dev.features.rw.RWFixer;
import net.minecraft.client.resources.server.DownloadedPackSource;
import net.minecraft.client.resources.server.PackReloadConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(DownloadedPackSource.class)
public abstract class RwPackSourceMixin {
    @ModifyVariable(method = "loadRequestedPacks", at = @At("HEAD"), argsOnly = true)
    private List<PackReloadConfig.IdAndPath> ruhtles$fixRwPacks(List<PackReloadConfig.IdAndPath> packs) {
        return RWFixer.process(packs);
    }
}
