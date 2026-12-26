package dev.optimization;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

public final class MapAtlases {
    public static final int SIZE = 2048;
    public static final int MAP = 128;
    private static final int ACROSS = SIZE / MAP;
    private static final int PER_ATLAS = ACROSS * ACROSS;
    private static final List<Identifier> IDS = new ArrayList<>();
    private static final List<Page> PAGES = new ArrayList<>();
    private static final Int2IntOpenHashMap SLOTS = new Int2IntOpenHashMap();
    private static final BitSet FILLED = new BitSet();
    private static int used;

    static {
        SLOTS.defaultReturnValue(-1);
    }

    private static final class Page extends AbstractTexture {
        Page(String label) {
            this.texture = RenderSystem.getDevice().createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM,
                SIZE, SIZE, 1, 1);
            this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
            this.sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
        }
    }

    private MapAtlases() {
    }

    public static void reset() {
        for (Identifier id : IDS) Minecraft.getInstance().getTextureManager().release(id);
        IDS.clear();
        PAGES.clear();
        SLOTS.clear();
        FILLED.clear();
        used = 0;
    }

    public static int claim(int mapId) {
        int known = SLOTS.get(mapId);
        if (known >= 0) return known;
        int slot = used++;
        if (slot / PER_ATLAS == PAGES.size()) {
            Identifier id = Identifier.fromNamespaceAndPath("ruhtles", "map_atlas/" + PAGES.size());
            Page page = new Page("ruhtles map atlas " + PAGES.size());
            Minecraft.getInstance().getTextureManager().register(id, page);
            IDS.add(id);
            PAGES.add(page);
        }
        SLOTS.put(mapId, slot);
        return slot;
    }

    public static int slot(int mapId) {
        return SLOTS.get(mapId);
    }

    public static int drawable(int mapId) {
        int slot = SLOTS.get(mapId);
        return slot >= 0 && FILLED.get(slot) ? slot : -1;
    }

    public static boolean filled(int slot) {
        return FILLED.get(slot);
    }

    public static void filled(int slot, boolean filled) {
        FILLED.set(slot, filled);
    }

    public static Identifier id(int slot) {
        return IDS.get(slot / PER_ATLAS);
    }

    public static GpuTexture texture(int slot) {
        return PAGES.get(slot / PER_ATLAS).getTexture();
    }

    public static int x(int slot) {
        return slot % PER_ATLAS % ACROSS * MAP;
    }

    public static int y(int slot) {
        return slot % PER_ATLAS / ACROSS * MAP;
    }
}
