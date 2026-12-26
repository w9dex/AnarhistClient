package dev.gfx.canvas.font;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;

final class FontAtlas implements AutoCloseable {
    static final int SIZE = 2048;
    private static final int GAP = 1;

    final GpuTexture texture;
    final GpuTextureView view;
    private int x = GAP;
    private int y = GAP;
    private int rowHeight;

    FontAtlas(String label) {
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, SIZE, SIZE, 1, 1);
        view = device.createTextureView(texture);

        try (NativeImage empty = new NativeImage(SIZE, SIZE, true)) {
            device.createCommandEncoder().writeToTexture(texture, empty);
        }
    }

    int[] allocate(int width, int height) {
        if (x + width + GAP > SIZE) {
            x = GAP;
            y += rowHeight + GAP;
            rowHeight = 0;
        }

        if (width + 2 * GAP > SIZE || y + height + GAP > SIZE) return null;

        int[] position = { x, y };
        x += width + GAP;
        rowHeight = Math.max(rowHeight, height);
        return position;
    }

    @Override
    public void close() {
        view.close();
        texture.close();
    }
}
