package dev.gfx.world;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Pose;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

public final class PlayerPreview {
    private static int width;
    private static int height;
    private static float size;
    private static float yaw;
    private static float pitch;
    private static long requested;
    private static @Nullable EntityRenderState ours;
    private static @Nullable EntityRenderState previous;
    private static @Nullable GpuTextureView view;

    private PlayerPreview() {
    }

    public static void request(int width, int height, float size, float yaw, float pitch) {
        PlayerPreview.width = Math.max(1, width);
        PlayerPreview.height = Math.max(1, height);
        PlayerPreview.size = size;
        PlayerPreview.yaw = yaw;
        PlayerPreview.pitch = pitch;
        requested = System.nanoTime();
    }

    public static void extract(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || System.nanoTime() - requested > 200_000_000L) {
            ours = null;
            return;
        }
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        EntityRenderState state = dispatcher.getRenderer(mc.player).createRenderState(mc.player, 1.0F);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf xRotation = new Quaternionf().rotateX((float) Math.toRadians(pitch));
        rotation.mul(xRotation);
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180.0F + yaw;
            living.yRot = yaw;
            living.xRot = living.pose != Pose.FALL_FLYING ? -pitch : 0;
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.scale = 1.0F;
        }
        previous = ours;
        ours = state;
        Vector3f translation = new Vector3f(0, state.boundingBoxHeight / 2.0F, 0);
        graphics.entity(state, Math.round(size), translation, rotation, xRotation, 0, 0, width, height);
    }

    public static boolean capture(EntityRenderState state, GpuTextureView texture) {
        if (state != ours || ours == null) return false;
        view = texture;
        return true;
    }

    public static boolean isPreview(@Nullable EntityRenderState state) {
        return state != null && (state == ours || state == previous);
    }

    public static @Nullable GpuTextureView view() {
        return Minecraft.getInstance().player == null ? null : view;
    }
}
