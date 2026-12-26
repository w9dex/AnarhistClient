package dev.gfx.canvas.font;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.jspecify.annotations.Nullable;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.stb.STBTruetype.*;

public final class Font implements AutoCloseable {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    static final int[] SIZES = { 32, 48, 64, 96 };
    private static final float MIN_RASTER = 32;
    private static final float OVERSAMPLE = 2.5f;
    private static final byte ON_EDGE = (byte) 128;

    private final String name;
    private final ByteBuffer data;
    private final STBTTFontinfo info;
    private final float scale;
    private final float ascent;
    private final float descent;
    private final float lineGap;

    private static final List<FontAtlas> ATLASES = new ArrayList<>();

    private static final int DIRECT = 0x500;
    private static final int SLOTS = 256;
    private final Int2ObjectMap<Glyph> glyphs = new Int2ObjectOpenHashMap<>();
    private final Glyph[] direct = new Glyph[DIRECT];
    private final float[] pairs = new float[SLOTS * SLOTS];
    private int slots;

    {
        java.util.Arrays.fill(pairs, Float.NaN);
    }
    private final it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap kerning = new it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap();
    private static final int WIDTH_CACHE = 4096;
    private final java.util.HashMap<String, Float> widths = new java.util.HashMap<>();
    private boolean closed;

    private Font(String name, byte[] bytes) {
        this.name = name;
        data = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
        info = STBTTFontinfo.malloc();

        // A .ttc collection holds several fonts and does not start with a font header, so take the first one inside it.
        int offset = Math.max(0, stbtt_GetFontOffsetForIndex(data, 0));
        if (!stbtt_InitFont(info, data, offset)) {
            info.free();
            MemoryUtil.memFree(data);
            throw new IllegalArgumentException("'" + name + "' is not a valid TrueType font");
        }

        scale = stbtt_ScaleForMappingEmToPixels(info, 1);
        int[] ascent = new int[1];
        int[] descent = new int[1];
        int[] lineGap = new int[1];
        stbtt_GetFontVMetrics(info, ascent, descent, lineGap);
        this.ascent = ascent[0] * scale;
        this.descent = -descent[0] * scale;
        this.lineGap = lineGap[0] * scale;
    }

    public static Font fromClasspath(String path) {
        try (InputStream in = Font.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalArgumentException("Missing font " + path);
            return new Font(path, in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read font " + path, e);
        }
    }

    // Symbols and emoji first, then the Han, kana and Hangul faces, so ideographs find a glyph instead of a box.
    private static final String[] FALLBACK_FILES = {"seguisym.ttf", "seguiemj.ttf", "segoeui.ttf", "arial.ttf",
        "msyh.ttc", "simsun.ttc", "msjh.ttc", "YuGothM.ttc", "meiryo.ttc", "msgothic.ttc", "malgun.ttf", "simsunb.ttf"};

    private static final List<Font> fallbacks = new ArrayList<>();
    private static int nextFallback;

    /**
     * The first loaded fallback that draws the codepoint. The CJK faces are tens of megabytes each, so a fallback is
     * only read from disk once every earlier one has been asked and come up short.
     */
    private static synchronized @Nullable Font fallbackFor(int codepoint) {
        for (int i = 0; ; i++) {
            while (i == fallbacks.size()) if (!loadFallback()) return null;
            Font fallback = fallbacks.get(i);
            if (fallback.has(codepoint)) return fallback;
        }
    }

    private static boolean loadFallback() {
        String windows = System.getenv("WINDIR");
        while (windows != null && nextFallback < FALLBACK_FILES.length) {
            java.nio.file.Path path = java.nio.file.Path.of(windows, "Fonts", FALLBACK_FILES[nextFallback++]);
            try {
                if (!java.nio.file.Files.exists(path)) continue;
                fallbacks.add(new Font(path.toString(), java.nio.file.Files.readAllBytes(path)));
                return true;
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not load the fallback font {}", path, e);
            }
        }
        return false;
    }

    private boolean has(int codepoint) {
        return stbtt_FindGlyphIndex(info, codepoint) != 0;
    }

    public String name() {
        return name;
    }

    public float ascent(float size) {
        return ascent * size;
    }

    public float descent(float size) {
        return descent * size;
    }

    public float height(float size) {
        return (ascent + descent) * size;
    }

    public float lineHeight(float size) {
        return (ascent + descent + lineGap) * size;
    }

    /**
     * The width of a string. Measuring walks every codepoint and its kerning, while the hud, the nametags and the
     * menu ask for the same strings every frame, so the measurement is kept per string: it is taken at size one and
     * scaled, which is exact, since the walk below only multiplies by the size at the end.
     */
    public float width(String text, float size) {
        Float known = widths.get(text);
        if (known != null) return known * size;
        float unit = measure(text);
        // Strings that keep changing, such as a frame counter, would grow this without end; starting over is cheaper
        // than tracking how old each one is, and the strings that do repeat are measured again on the next frame.
        if (widths.size() >= WIDTH_CACHE) widths.clear();
        widths.put(text, unit);
        return unit * size;
    }

    private float measure(String text) {
        float size = 1;
        float widest = 0;
        float width = 0;
        Glyph previous = null;

        for (int i = 0; i < text.length(); ) {
            int codepoint = text.codePointAt(i);
            i += Character.charCount(codepoint);

            if (codepoint == '\n') {
                widest = Math.max(widest, width);
                width = 0;
                previous = null;
                continue;
            }

            Glyph glyph = glyph(codepoint);
            if (previous != null) width += kerning(previous, glyph);
            width += glyph.advance;
            previous = glyph;
        }

        return Math.max(widest, width) * size;
    }

    public String trim(String text, float size, float maxWidth) {
        float width = 0;
        Glyph previous = null;

        for (int i = 0; i < text.length(); ) {
            int codepoint = text.codePointAt(i);
            Glyph glyph = glyph(codepoint);
            float advance = (previous != null ? kerning(previous, glyph) : 0) + glyph.advance;
            if ((width + advance) * size > maxWidth) return text.substring(0, i);

            width += advance;
            previous = glyph;
            i += Character.charCount(codepoint);
        }

        return text;
    }

    public void layout(String text, float x, float y, float size, float pixelSize, GlyphConsumer consumer) {
        int sizeIndex = sizeIndex(pixelSize);
        float penX = x;
        float baseline = y + ascent * size;
        Glyph previous = null;

        for (int i = 0; i < text.length(); ) {
            int codepoint = text.codePointAt(i);
            i += Character.charCount(codepoint);

            if (codepoint == '\n') {
                penX = x;
                baseline += lineHeight(size);
                previous = null;
                continue;
            }

            Glyph glyph = glyph(codepoint);
            if (previous != null) penX += kerning(previous, glyph) * size;

            GlyphBitmap bitmap = bitmap(glyph, sizeIndex);
            if (bitmap != null) {
                consumer.accept(bitmap, penX + bitmap.xOffset * size, baseline + bitmap.yOffset * size);
            }

            penX += glyph.advance * size;
            previous = glyph;
        }
    }

    public Glyph glyph(int codepoint) {
        if (codepoint < 0 || codepoint >= DIRECT) return lookup(codepoint);
        Glyph glyph = direct[codepoint];
        if (glyph != null) return glyph;
        glyph = lookup(codepoint);
        if (glyph.slot < 0 && glyph.owner == null && slots < SLOTS) glyph.slot = slots++;
        return direct[codepoint] = glyph;
    }

    private Glyph lookup(int codepoint) {
        Glyph glyph = glyphs.get(codepoint);

        if (glyph == null) {
            int index = stbtt_FindGlyphIndex(info, codepoint == '\t' ? ' ' : codepoint);
            if (index == 0 && codepoint > 0x7F) {
                Font fallback = fallbackFor(codepoint);
                if (fallback != null && fallback != this) {
                    Glyph borrowed = fallback.glyph(codepoint);
                    Glyph own = new Glyph(borrowed.index, borrowed.advance);
                    own.owner = fallback;
                    glyphs.put(codepoint, own);
                    return own;
                }
            }
            int[] advance = new int[1];
            int[] leftSideBearing = new int[1];
            stbtt_GetGlyphHMetrics(info, index, advance, leftSideBearing);

            glyph = new Glyph(index, advance[0] * scale * (codepoint == '\t' ? 4 : 1));
            glyphs.put(codepoint, glyph);
        }

        return glyph;
    }

    public float[] bounds(int codepoint) {
        int[] x0 = new int[1], y0 = new int[1], x1 = new int[1], y1 = new int[1];
        if (!stbtt_GetGlyphBox(info, glyph(codepoint).index, x0, y0, x1, y1)) {
            LOGGER.warn("{} has no glyph for U+{}", name, Integer.toHexString(codepoint).toUpperCase(java.util.Locale.ROOT));
            return new float[4];
        }
        return new float[] { x0[0] * scale, y0[0] * scale, x1[0] * scale, y1[0] * scale };
    }

    private float kerning(Glyph left, Glyph right) {
        if (left.owner != null || right.owner != null) return 0;
        if (left.slot >= 0 && right.slot >= 0) {
            int at = left.slot * SLOTS + right.slot;
            float cached = pairs[at];
            return cached == cached ? cached : (pairs[at] = stbtt_GetGlyphKernAdvance(info, left.index, right.index) * scale);
        }
        long key = (long) left.index << 32 | (right.index & 0xFFFFFFFFL);
        float value = kerning.getOrDefault(key, Float.NaN);
        if (Float.isNaN(value)) {
            value = stbtt_GetGlyphKernAdvance(info, left.index, right.index) * scale;
            kerning.put(key, value);
        }
        return value;
    }

    private static int sizeIndex(float pixelSize) {
        float wanted = Math.max(MIN_RASTER, pixelSize * OVERSAMPLE);
        for (int i = 0; i < SIZES.length; i++) {
            if (SIZES[i] >= wanted) return i;
        }

        return SIZES.length - 1;
    }

    private @Nullable GlyphBitmap bitmap(Glyph glyph, int sizeIndex) {
        if (!glyph.rasterized[sizeIndex]) {
            glyph.rasterized[sizeIndex] = true;
            glyph.bitmaps[sizeIndex] = glyph.owner != null ? glyph.owner.rasterize(glyph, SIZES[sizeIndex]) : rasterize(glyph, SIZES[sizeIndex]);
        }

        return glyph.bitmaps[sizeIndex];
    }

    private @Nullable GlyphBitmap rasterize(Glyph glyph, int pixelSize) {
        if (closed) throw new IllegalStateException("Font " + name + " is closed");
        RenderSystem.assertOnRenderThread();

        int padding = pixelSize / 8;
        int[] width = new int[1];
        int[] height = new int[1];
        int[] xOffset = new int[1];
        int[] yOffset = new int[1];
        ByteBuffer sdf = stbtt_GetGlyphSDF(info, scale * pixelSize, glyph.index, padding, ON_EDGE, 128f / padding, width, height, xOffset, yOffset);
        if (sdf == null) return null;

        try {
            int w = width[0];
            int h = height[0];
            FontAtlas atlas = null;
            int[] position = null;

            if (!ATLASES.isEmpty()) {
                atlas = ATLASES.getLast();
                position = atlas.allocate(w, h);
            }

            if (position == null) {
                atlas = new FontAtlas("Font atlas #" + ATLASES.size());
                ATLASES.add(atlas);
                position = atlas.allocate(w, h);
                if (position == null) return null;
            }

            try (NativeImage image = new NativeImage(w, h, false)) {
                for (int py = 0; py < h; py++) {
                    for (int px = 0; px < w; px++) {
                        int distance = sdf.get(py * w + px) & 0xFF;
                        image.setPixel(px, py, distance << 24 | 0xFFFFFF);
                    }
                }

                RenderSystem.getDevice().createCommandEncoder().writeToTexture(atlas.texture, image, 0, 0, position[0], position[1]);
            }

            float size = pixelSize;
            return new GlyphBitmap(
                atlas,
                xOffset[0] / size,
                yOffset[0] / size,
                w / size,
                h / size,
                position[0] / (float) FontAtlas.SIZE,
                position[1] / (float) FontAtlas.SIZE,
                (position[0] + w) / (float) FontAtlas.SIZE,
                (position[1] + h) / (float) FontAtlas.SIZE
            );
        } finally {
            stbtt_FreeSDF(sdf);
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;

        glyphs.clear();
        kerning.clear();
        widths.clear();
        info.free();
        MemoryUtil.memFree(data);
    }

    @FunctionalInterface
    public interface GlyphConsumer {
        void accept(GlyphBitmap bitmap, float x, float y);
    }
}
