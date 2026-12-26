package dev.gfx.world;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

public final class Projector {
    private static final Matrix4f MATRIX = new Matrix4f();
    private static final Vector4f POINT = new Vector4f();
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f LEVEL_PROJECTION = new Matrix4f();
    private static boolean hasLevelProjection;
    private static final Matrix4f SKY_PROJECTION = new Matrix4f();

    public static void setLevelProjection(Matrix4f projection, Matrix4f stableSkyProjection) {
        LEVEL_PROJECTION.set(projection);
        SKY_PROJECTION.set(stableSkyProjection);
        hasLevelProjection = true;
    }

    private static final Matrix4f LEVEL_VIEW = new Matrix4f();
    private static net.minecraft.world.phys.Vec3 levelCamera;
    private static float levelPartial = -1;

    public static float partialTicks(float fallback) {
        return levelPartial >= 0 ? levelPartial : fallback;
    }

    public static void setLevelCamera(net.minecraft.world.phys.Vec3 position, Matrix4f viewRotation, float partialTicks) {
        if (position == null || viewRotation == null) return;
        levelPartial = partialTicks;
        levelCamera = position;
        LEVEL_VIEW.set(viewRotation);
    }

    public static net.minecraft.world.phys.Vec3 cameraPos() {
        return levelCamera != null ? levelCamera : Minecraft.getInstance().gameRenderer.mainCamera().position();
    }

    private static Matrix4f view(Camera camera, Matrix4f dest) {
        return levelCamera != null ? dest.set(LEVEL_VIEW) : camera.getViewRotationMatrix(dest);
    }

    private Projector() {
    }

    public static Matrix4f levelMatrix(Camera camera, Matrix4f dest) {
        if (!hasLevelProjection) return camera.getViewRotationProjectionMatrix(dest);
        Matrix4f view = view(camera, new Matrix4f());
        return dest.set(LEVEL_PROJECTION).mul(view);
    }

    public static Matrix4f skyMatrix(Camera camera, Matrix4f dest) {
        if (!hasLevelProjection) return camera.getViewRotationProjectionMatrix(dest);
        return dest.set(SKY_PROJECTION).mul(view(camera, new Matrix4f()));
    }

    public static Vector3f worldRay(Matrix4f inverse, float x, float y) {
        var near = inverse.transformProject(new Vector3f(x, y, 0.75f));
        return inverse.transformProject(new Vector3f(x, y, 0.25f)).sub(near);
    }

    public static boolean toScreen(Vec3 world, float[] out) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.mainCamera();
        if (hasLevelProjection) MATRIX.set(LEVEL_PROJECTION).mul(view(camera, VIEW));
        else camera.getViewRotationProjectionMatrix(MATRIX);
        Vec3 relative = world.subtract(cameraPos());
        POINT.set((float) relative.x, (float) relative.y, (float) relative.z, 1);
        MATRIX.transform(POINT);
        out[2] = POINT.w;
        if (POINT.w <= 1.0e-3f) return false;
        out[0] = (POINT.x / POINT.w + 1) / 2 * mc.getWindow().getGuiScaledWidth();
        out[1] = (1 - POINT.y / POINT.w) / 2 * mc.getWindow().getGuiScaledHeight();
        return true;
    }

    public static float @Nullable [] toScreen(Vec3 world) {
        Minecraft mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.mainCamera();
        if (hasLevelProjection) MATRIX.set(LEVEL_PROJECTION).mul(view(camera, VIEW));
        else camera.getViewRotationProjectionMatrix(MATRIX);
        Vec3 relative = world.subtract(cameraPos());
        POINT.set((float) relative.x, (float) relative.y, (float) relative.z, 1);
        MATRIX.transform(POINT);
        if (POINT.w <= 0.05f) return null;
        float width = mc.getWindow().getGuiScaledWidth();
        float height = mc.getWindow().getGuiScaledHeight();
        float x = (POINT.x / POINT.w + 1) / 2 * width;
        float y = (1 - POINT.y / POINT.w) / 2 * height;
        return new float[] { x, y };
    }
}
