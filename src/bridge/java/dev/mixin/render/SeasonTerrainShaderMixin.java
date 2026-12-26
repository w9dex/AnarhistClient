package dev.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gfx.world.SeasonTerrain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ShaderManager.class)
public abstract class SeasonTerrainShaderMixin {
    @ModifyExpressionValue(method = "loadShader", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/packs/resources/Resource;readAllAsString()Ljava/lang/String;"))
    private static String ruhtles$seasonTerrainSource(String source, Identifier id) {
        if (!id.getNamespace().equals("minecraft")) return source;
        return switch (id.getPath()) {
            case "shaders/core/terrain.vsh" -> SeasonTerrain.vertexSource(source);
            case "shaders/core/terrain.fsh" -> SeasonTerrain.fragmentSource(source);
            default -> source;
        };
    }
}
