package dev.gfx.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gfx.canvas.Pipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class EspBoxFx {
    private static RenderType type;
    private final List<float[]> boxes = new ArrayList<>();

    private static RenderType type() {
        if (type == null) type = RenderType.create("ruhtles_esp_box", RenderSetup.builder(Pipelines.ESP_BOX).sortOnUpload().createRenderSetup());
        return type;
    }

    public void add(AABB box, int bottom, int top, boolean outline, float noise) {
        boxes.add(new float[] { (float) box.minX, (float) box.minY, (float) box.minZ, (float) box.maxX, (float) box.maxY, (float) box.maxZ,
            Float.intBitsToFloat(bottom), Float.intBitsToFloat(top), outline ? 1 : 0, Math.round(Math.clamp(noise, 0, 1) * 10) });
    }

    public void submit(World3D world) {
        if (boxes.isEmpty()) return;
        Vec3 cam = world.camera();
        float seconds = (System.nanoTime() % 600_000_000_000L) / 1.0e9f + 1;
        List<float[]> list = new ArrayList<>(boxes);
        boxes.clear();
        world.submitAfterTerrain(type(), (pose, buffer) -> {
            for (float[] b : list) {
                float x0 = (float) (b[0] - cam.x), y0 = (float) (b[1] - cam.y), z0 = (float) (b[2] - cam.z);
                float x1 = (float) (b[3] - cam.x), y1 = (float) (b[4] - cam.y), z1 = (float) (b[5] - cam.z);
                int bottom = Float.floatToRawIntBits(b[6]);
                int top = Float.floatToRawIntBits(b[7]);
                float time = b[8] > 0 ? seconds : -seconds;
                float level = b[9] * 2;
                float[] xs = { x0, x1, x1, x0, x0 };
                float[] zs = { z0, z0, z1, z1, z0 };
                for (int i = 0; i < 4; i++) {
                    float face = i / 4f;
                    vertex(buffer, pose, xs[i], y0, zs[i], bottom, time, level, -1, 1, face);
                    vertex(buffer, pose, xs[i + 1], y0, zs[i + 1], bottom, time, level, 1, 1, face);
                    vertex(buffer, pose, xs[i + 1], y1, zs[i + 1], top, time, level + 1, 1, 1, face);
                    vertex(buffer, pose, xs[i], y1, zs[i], top, time, level + 1, -1, 1, face);
                }
                for (int cap = 0; cap < 2; cap++) {
                    float y = cap == 0 ? y0 : y1;
                    int color = cap == 0 ? bottom : top;
                    float v = level + cap;
                    vertex(buffer, pose, x0, y, z0, color, time, v, -1, -1, -1);
                    vertex(buffer, pose, x1, y, z0, color, time, v, 1, -1, -1);
                    vertex(buffer, pose, x1, y, z1, color, time, v, 1, -1, 1);
                    vertex(buffer, pose, x0, y, z1, color, time, v, -1, -1, 1);
                }
            }
        });
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int color, float time, float v,
                               float nx, float ny, float nz) {
        buffer.addVertex(pose, x, y, z).setUv(time, v).setColor(color).setNormal(nx, ny, nz);
    }
}
