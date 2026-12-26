package dev.features.browser;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.texture.AbstractTexture;

import java.nio.ByteBuffer;

final class WebTexture extends AbstractTexture {
    private final String label;
    private int width;
    private int height;

    WebTexture(String label) {
        this.label = label;
        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        resize(1, 1);
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    void resize(int width, int height) {
        if (texture != null && width == this.width && height == this.height) return;
        releaseTextures();
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> label, 5, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        textureView = device.createTextureView(texture);
        this.width = width;
        this.height = height;
    }

    void upload(ByteBuffer pixels, int top, int bottom) {
        if (texture == null || bottom <= top) return;
        ByteBuffer rows = pixels.slice(top * width * 4, (bottom - top) * width * 4);
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, rows, 0, 0, 0, top, width, bottom - top);
    }
}
