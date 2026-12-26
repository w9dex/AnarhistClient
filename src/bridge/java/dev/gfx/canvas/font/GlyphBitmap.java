package dev.gfx.canvas.font;

import com.mojang.renderpearl.api.textures.GpuTextureView;

public final class GlyphBitmap {
    final FontAtlas atlas;
    public final float xOffset;
    public final float yOffset;
    public final float width;
    public final float height;
    public final float u0;
    public final float v0;
    public final float u1;
    public final float v1;

    GlyphBitmap(FontAtlas atlas, float xOffset, float yOffset, float width, float height, float u0, float v0, float u1, float v1) {
        this.atlas = atlas;
        this.xOffset = xOffset;
        this.yOffset = yOffset;
        this.width = width;
        this.height = height;
        this.u0 = u0;
        this.v0 = v0;
        this.u1 = u1;
        this.v1 = v1;
    }

    public GpuTextureView texture() {
        return atlas.view;
    }
}
