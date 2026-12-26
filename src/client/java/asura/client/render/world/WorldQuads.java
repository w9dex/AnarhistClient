package asura.client.render.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Translucent coloured quads in the world. All coordinates are relative to the camera. */
public final class WorldQuads {
	private final PoseStack.Pose pose;
	private final VertexConsumer buffer;

	private WorldQuads(PoseStack.Pose pose, VertexConsumer buffer) {
		this.pose = pose;
		this.buffer = buffer;
	}

	public interface Painter {
		/** Returns the drawing to submit this frame, or null. */
		Consumer<WorldQuads> paint(Vec3 camera);
	}

	public static void register(Painter painter) {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			Consumer<WorldQuads> draw = painter.paint(context.levelState().cameraRenderState.pos);
			if (draw != null) {
				context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.debugFilledBox(),
					(pose, buffer) -> draw.accept(new WorldQuads(pose, buffer)));
			}
		});
	}

	public static int alpha(int color, float a) {
		return color & 0xFFFFFF | (int) (Math.clamp(a, 0f, 1f) * 255) << 24;
	}

	public static int mix(int a, int b, float t) {
		int out = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			int from = a >>> shift & 255, to = b >>> shift & 255;
			out |= Math.round(from + (to - from) * t) << shift;
		}
		return out;
	}

	public void vertex(float x, float y, float z, int color) {
		buffer.addVertex(pose, x, y, z).setColor(color);
	}

	public void quad(int color, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
		for (Vec3 p : new Vec3[]{a, b, c, d}) {
			vertex((float) p.x, (float) p.y, (float) p.z, color);
		}
	}

	/** Twelve numbers: four corners in the local space of m. */
	public void quad(Matrix4f m, int color, float... p) {
		Vector3f v = new Vector3f();
		for (int i = 0; i < 12; i += 3) {
			m.transformPosition(p[i], p[i + 1], p[i + 2], v);
			vertex(v.x, v.y, v.z, color);
		}
	}

	public void cuboid(Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int c) {
		quad(m, c, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
		quad(m, c, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
		quad(m, c, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
		quad(m, c, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
		quad(m, c, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
		quad(m, c, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
	}
}
