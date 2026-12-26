package dev.gfx.canvas.font;

import org.jspecify.annotations.Nullable;

public final class Glyph {
    final int index;
    public final float advance;
    @Nullable Font owner;
    int slot = -1;

    final @Nullable GlyphBitmap[] bitmaps = new GlyphBitmap[Font.SIZES.length];
    final boolean[] rasterized = new boolean[Font.SIZES.length];

    Glyph(int index, float advance) {
        this.index = index;
        this.advance = advance;
    }
}
