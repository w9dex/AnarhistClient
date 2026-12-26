package dev.mixin.render;

import dev.features.visuals.world.Flower;
import dev.gfx.world.FlowerPetals;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.concurrent.Executor;

@Mixin(SpriteLoader.class)
public abstract class SpriteLoaderMixin {
    @Shadow @Final private Identifier location;

    @Inject(method = "stitch", at = @At("HEAD"))
    private void ruhtles$paintFlowers(List<SpriteContents> sprites, int maxMipmapLevels, Executor executor,
                                      CallbackInfoReturnable<SpriteLoader.Preparations> cir) {
        if (location.equals(TextureAtlas.LOCATION_BLOCKS)) FlowerPetals.onBlockAtlasStitch(sprites, Flower.wantsPetals());
    }
}
