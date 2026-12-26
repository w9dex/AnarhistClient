package dev.features.characters.style;

import dev.gfx.canvas.Pipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/** The render types of styled characters: a texture and its material map through the material shader. */
public final class StyleRender {
    private static final Map<String, RenderType> TYPES = new HashMap<>();

    private StyleRender() {
    }

    public static RenderType type(Identifier texture, Identifier material) {
        String key = texture + "|" + material;
        synchronized (TYPES) {
            return TYPES.computeIfAbsent(key, k -> RenderType.create("ruhtles_character_material",
                RenderSetup.builder(Pipelines.CHARACTER_MATERIAL)
                    .withTexture("Sampler0", texture)
                    .withTexture("MaterialSampler", material)
                    .useLightmap()
                    .useOverlay()
                    .affectsCrumbling()
                    .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                    .createRenderSetup()));
        }
    }
}
