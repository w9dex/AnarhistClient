package dev.features.recorder;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPipelines;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.util.Optional;
import java.util.function.Supplier;

final class Capture {
    private static final int SLOTS = 4;
    private static final Supplier<String> BLIT_LABEL = () -> "Recorder downscale";

    final Session session;
    private final Slot[] slots = new Slot[SLOTS];
    private @Nullable GpuTexture scaled;
    private @Nullable GpuTextureView scaledView;
    private long lastIndex = -1;
    private long nextTicket;
    private boolean closed;

    Capture(Session session) {
        this.session = session;
        GpuDevice device = RenderSystem.getDevice();
        long size = (long) session.width * session.height * 4;
        try {
            for (int i = 0; i < SLOTS; i++) {
                slots[i] = new Slot(device.createBuffer(() -> "Recorder readback", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, size));
            }
        } catch (RuntimeException e) {
            for (Slot slot : slots) if (slot != null) slot.buffer.close();
            throw e;
        }
    }

    long nextTicket() {
        return nextTicket;
    }

    long currentIndex() {
        return Math.max(lastIndex, (System.nanoTime() - session.startNs) / session.periodNs);
    }

    void frame(RenderTarget target) {
        long index = (System.nanoTime() - session.startNs) / session.periodNs;
        if (index <= lastIndex) return;
        lastIndex = index;

        Slot slot = null;
        for (Slot s : slots) {
            if (!s.busy) {
                slot = s;
                break;
            }
        }
        if (slot == null) return;

        GpuTexture color = target.getColorTexture();
        GpuTextureView colorView = target.getColorTextureView();
        if (color == null || colorView == null) return;

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuTexture source = color;
        if (color.getWidth(0) != session.width || color.getHeight(0) != session.height) {
            source = downscale(encoder, colorView);
        }
        slot.busy = true;
        slot.index = index;
        encoder.copyTextureToBuffer(source, slot.buffer, 0L, slot.onCopied, 0);
    }

    private GpuTexture downscale(CommandEncoder encoder, GpuTextureView colorView) {
        GpuTexture texture = scaled;
        GpuTextureView view = scaledView;
        if (texture == null || view == null) {
            GpuDevice device = RenderSystem.getDevice();
            texture = device.createTexture("Recorder downscale", GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM, session.width, session.height, 1, 1);
            view = device.createTextureView(texture);
            scaled = texture;
            scaledView = view;
        }
        try (RenderPass pass = encoder.createRenderPass(BLIT_LABEL, view, Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.TRACY_BLIT));
            pass.setUniform("InSampler", colorView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
        return texture;
    }

    private void copied(Slot slot) {
        slot.busy = false;
        if (closed) {
            slot.buffer.close();
            return;
        }
        Frame frame = session.free.poll();
        if (frame == null) return;

        frame.failed = false;
        try (GpuBufferSlice.MappedView view = slot.buffer.map(true, false)) {
            long src = MemoryUtil.memAddress(view.data());
            int row = session.width * 4;
            int height = session.height;
            for (int y = 0; y < height; y++) {
                MemoryUtil.memCopy(src + (long) (height - 1 - y) * row, frame.pixels + (long) y * row, row);
            }
        } catch (RuntimeException e) {
            frame.failed = true;
        }
        frame.videoIndex = slot.index;
        frame.ticket = nextTicket++;
        session.encode.offer(frame);
        session.wakeWorkers();
    }

    void close() {
        closed = true;
        for (Slot slot : slots) if (!slot.busy) slot.buffer.close();
        if (scaledView != null) scaledView.close();
        if (scaled != null) scaled.close();
        scaledView = null;
        scaled = null;
    }

    private final class Slot {
        final GpuBuffer buffer;
        final Runnable onCopied = () -> copied(this);
        boolean busy;
        long index;

        Slot(GpuBuffer buffer) {
            this.buffer = buffer;
        }
    }
}
