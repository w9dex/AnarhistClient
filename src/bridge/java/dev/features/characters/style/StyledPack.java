package dev.features.characters.style;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.boot.Ruhtles;
import dev.features.characters.CharacterPack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Everything a character needs for the Ruthless style, made once when the pack loads (off the render thread) so the
 * style turns on and off at once: its {@link CharacterStyle}, the restyled textures and their material maps, the
 * {@link Gear} and the texture of the gear. The images go to the GPU the first time they are drawn.
 */
public final class StyledPack {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-characters");

    public final CharacterStyle style;
    public final @Nullable Gear gear;
    private final String id;
    private final Map<String, NativeImage> pending = new HashMap<>();
    private final Map<String, Identifier> uploaded = new HashMap<>();
    private final List<String> names = new ArrayList<>();

    private StyledPack(String id, CharacterStyle style, @Nullable Gear gear) {
        this.id = id;
        this.style = style;
        this.gear = gear;
    }

    /**
     * Builds the style of a pack from its decoded textures (left as they are). Never throws: a part that fails is
     * left out and logged.
     */
    public static @Nullable StyledPack build(CharacterPack pack, Map<String, NativeImage> textures, @Nullable String styleJson) {
        if (CharacterStyle.isOff(styleJson)) {
            LOGGER.info("Style is off for character {} (server checks)", pack.id());
            return null;
        }
        try {
            long start = System.nanoTime();
            float headRatio = Gear.headRatio(pack);
            boolean youthful = headRatio > Gear.YOUNG_RATIO;
            CharacterStyle style = CharacterStyle.of(pack.id(), styleJson, youthful);
            Gear gear = null;
            try {
                gear = Gear.build(pack, style);
            } catch (RuntimeException e) {
                LOGGER.warn("No gear for character {}", pack.id(), e);
            }
            StyledPack styled = new StyledPack(pack.id(), style, gear);
            for (Map.Entry<String, NativeImage> entry : textures.entrySet()) {
                NativeImage image = entry.getValue();
                int w = image.getWidth(), h = image.getHeight();
                StyleTextures.Result result = StyleTextures.restyle(pack, entry.getKey(), image.getPixels(), w, h, style);
                styled.put("c/" + entry.getKey(), image(result.color(), w, h));
                styled.put("m/" + entry.getKey(), image(result.material(), w, h));
            }
            if (gear != null) {
                GearAtlas atlas = new GearAtlas(style);
                styled.put("gear/color", image(atlas.color, GearAtlas.WIDTH, GearAtlas.HEIGHT));
                styled.put("gear/material", image(atlas.material, GearAtlas.WIDTH, GearAtlas.HEIGHT));
            }
            LOGGER.info("Styled character {} in {} ms (head {}): {}, gear {} vertices", pack.id(), (System.nanoTime() - start) / 1_000_000,
                String.format(Locale.ROOT, "%.3f", headRatio), style, gear == null ? 0 : gear.vertexCount());
            return styled;
        } catch (RuntimeException e) {
            LOGGER.error("Could not style character {}", pack.id(), e);
            return null;
        }
    }

    private static NativeImage image(int[] argb, int w, int h) {
        NativeImage image = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) image.setPixel(x, y, argb[y * w + x]);
        }
        return image;
    }

    private void put(String name, NativeImage image) {
        pending.put(name, image);
        names.add(name);
    }

    /** The restyled colors of a texture of the pack. Render thread only. */
    public @Nullable Identifier color(String texture) {
        return texture("c/" + texture);
    }

    /** The material map of a texture of the pack. Render thread only. */
    public @Nullable Identifier material(String texture) {
        return texture("m/" + texture);
    }

    public @Nullable Identifier gearColor() {
        return texture("gear/color");
    }

    public @Nullable Identifier gearMaterial() {
        return texture("gear/material");
    }

    private @Nullable Identifier texture(String name) {
        Identifier done = uploaded.get(name);
        if (done != null) return done;
        NativeImage image = pending.remove(name);
        if (image == null) return null;
        String path = "characters/" + safe(id) + "/styled/" + safe(name);
        Identifier key = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, path);
        String label = "ruhtles styled character " + id + " " + name;
        Minecraft.getInstance().getTextureManager().register(key, new DynamicTexture(() -> label, image) {
            @Override
            public GpuSampler getSampler() {
                return RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
            }
        });
        uploaded.put(name, key);
        return key;
    }

    private static String safe(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
    }

    /** The accent of the palette as a vertex color, for the colored rim light of the material shader. */
    public int accentVertexColor() {
        return 0xFF000000 | (style.accentColor & 0xFFFFFF);
    }

    /** Frees the images and the textures. Render thread only (or never uploaded). */
    public void close() {
        pending.values().forEach(NativeImage::close);
        pending.clear();
        for (Identifier key : uploaded.values()) Minecraft.getInstance().getTextureManager().release(key);
        uploaded.clear();
    }
}
