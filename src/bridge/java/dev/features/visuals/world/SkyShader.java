package dev.features.visuals.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.gfx.canvas.Pipelines;
import dev.gfx.world.Projector;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;

public class SkyShader extends Module {
    public static final List<String> PRESETS = List.of("None", "Crimea", "Vortex", "Nebula Warp", "Nebula", "Plasma", "Atmosphere");

    private static final float STILL_PHASE = 12f;
    private static final int VERTEX_BYTES = 10 * Float.BYTES;

    private final ModeSetting preset = add(new ModeSetting("Preset", "Which sky shader to draw", "Crimea", PRESETS));
    private final BooleanSetting animation = add(new BooleanSetting("Animation", "Animates the sky independently of the camera", false));
    private final ColorSetting color = add(new ColorSetting("Color", "The tint handed to the shader", 0xFFFFFFFF));

    public SkyShader() {
        super("SkyShader", "A fixed sky backdrop with optional animation", Category.RENDER);
    }

    public static boolean replacesSky() {
        return activeSky() != null;
    }

    public static boolean hasFixedBackdrop() {
        SkyShader sky = activeSky();
        return sky != null && !sky.animation.isEnabled();
    }

    private static @Nullable SkyShader activeSky() {
        var modules = dev.boot.Ruhtles.MODULES;
        if (modules == null) return null;
        SkyShader sky = modules.get(SkyShader.class);
        return sky.isEnabled() && sky.presetIndex() >= 0 ? sky : null;
    }

    private int presetIndex() {
        return PRESETS.indexOf(preset.get()) - 1;
    }

    public static boolean drawBackdrop(RenderTarget target) {
        SkyShader sky = activeSky();
        if (sky == null) return false;

        int index = sky.presetIndex();
        float time = sky.animation.isEnabled()
            ? (System.nanoTime() % 3_600_000_000_000L) / 1_000_000_000.0f : STILL_PHASE;
        int tint = sky.color.getColor();
        var camera = Minecraft.getInstance().gameRenderer.mainCamera();
        var inverse = Projector.skyMatrix(camera, new Matrix4f()).invert();
        var encoder = RenderSystem.getDevice().createCommandEncoder();

        // Draw in Minecraft's sky pass. Terrain, clouds and particles are drawn after it.
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = stack.malloc(3 * VERTEX_BYTES);
            skyVertex(data, inverse, -1, -1, time, tint);
            skyVertex(data, inverse,  3, -1, time, tint);
            skyVertex(data, inverse, -1,  3, time, tint);
            var vertices = encoder.transientMemory().uploadGpu(data.flip(), 16, GpuBuffer.USAGE_VERTEX);
            try (var pass = encoder.createRenderPass(() -> "ruhtles sky", target.getColorTextureView(), Optional.empty())) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(Pipelines.SKY[index]));
                pass.setVertexBuffer(0, vertices);
                pass.draw(3, 1, 0, 0);
            }
        }
        return true;
    }

    private static void skyVertex(ByteBuffer data, Matrix4f inverse, float x, float y, float time, int tint) {
        var ray = Projector.worldRay(inverse, x, y);
        data.putFloat(x).putFloat(y).putFloat(ray.x).putFloat(ray.y).putFloat(ray.z).putFloat(time);
        data.putFloat((tint >>> 16 & 255) / 255f).putFloat((tint >>> 8 & 255) / 255f)
            .putFloat((tint & 255) / 255f).putFloat((tint >>> 24) / 255f);
    }
}
