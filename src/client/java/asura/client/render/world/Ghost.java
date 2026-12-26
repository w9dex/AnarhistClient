package asura.client.render.world;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/** A frozen player pose, drawn as a simple box model. */
public record Ghost(double x, double y, double z, float bodyYaw, float headYaw, float pitch,
		float swing, float amount, boolean sneak, boolean glide, boolean swim, long born) {
	private static final float RAD = (float) (Math.PI / 180.0);
	private static final float PI = (float) Math.PI;

	public static Ghost of(AbstractClientPlayer p) {
		return new Ghost(p.getX(), p.getY(), p.getZ(), p.yBodyRot, p.yHeadRot, p.getXRot(),
			p.walkAnimation.position(1f), Math.min(p.walkAnimation.speed(1f), 1f),
			p.isCrouching(), p.isFallFlying(), p.isVisuallySwimming(), System.nanoTime());
	}

	public void draw(WorldQuads q, double rx, double ry, double rz, int limb, float opacity) {
		Matrix4f root = new Matrix4f()
			.translate((float) rx, (float) ry - (sneak ? 0.125f : 0f), (float) rz)
			.rotateY((180f - bodyYaw) * RAD);
		if (glide || swim) {
			root.rotateX((-90f - pitch) * RAD);
			if (swim) {
				root.translate(0f, -1f, 0.3f);
			}
		}
		root.scale(-0.9375f, -0.9375f, 0.9375f).translate(0f, -1.501f, 0f);
		float step = swing * 0.6662f;
		float rightArm = (float) Math.cos(step + PI) * amount;
		float leftArm = (float) Math.cos(step) * amount;
		float rightLeg = (float) Math.cos(step) * 1.4f * amount;
		float leftLeg = (float) Math.cos(step + PI) * 1.4f * amount;
		float headY = 0, bodyY = 0, armY = 2, legZ = 0, bend = 0;
		if (sneak) {
			headY = 4.2f;
			bodyY = 3.2f;
			armY = 5.2f;
			legZ = 4;
			bend = 0.5f;
			rightArm += 0.4f;
			leftArm += 0.4f;
		}
		float yaw = Mth.wrapDegrees(headYaw - bodyYaw) * RAD;
		float headPitch = glide ? -PI / 4 : pitch * RAD;
		int head = WorldQuads.mix(limb, 0xFFFFFFFF, 0.2f);
		part(q, root, 0, headY, 0, headPitch, yaw, -4, -8, -4, 4, 0, 4, head, opacity);
		part(q, root, 0, bodyY, 0, bend, 0, -4, 0, -2, 4, 12, 2, limb, opacity);
		part(q, root, -5, armY, 0, rightArm, 0, -3, -2, -2, 1, 10, 2, limb, opacity);
		part(q, root, 5, armY, 0, leftArm, 0, -1, -2, -2, 3, 10, 2, limb, opacity);
		part(q, root, -1.9f, 12, legZ, rightLeg, 0, -2, 0, -2, 2, 12, 2, limb, opacity);
		part(q, root, 1.9f, 12, legZ, leftLeg, 0, -2, 0, -2, 2, 12, 2, limb, opacity);
	}

	private static void part(WorldQuads q, Matrix4f root, float px, float py, float pz, float pitch, float yaw,
			float x0, float y0, float z0, float x1, float y1, float z1, int color, float opacity) {
		Matrix4f m = new Matrix4f(root).translate(px / 16f, py / 16f, pz / 16f).rotateZYX(0, yaw, pitch).scale(1 / 16f);
		int fill = WorldQuads.alpha(color, opacity);
		int edge = WorldQuads.alpha(WorldQuads.mix(color, 0xFFFFFFFF, 0.5f), opacity * 2f);
		q.cuboid(m, x0, y0, z0, x1, y1, z1, fill);
		float w = 0.12f;
		float[] xs = {x0, x1}, ys = {y0, y1}, zs = {z0, z1};
		for (float a : ys) {
			for (float b : zs) {
				q.cuboid(m, x0 - w, a - w, b - w, x1 + w, a + w, b + w, edge);
			}
		}
		for (float a : xs) {
			for (float b : zs) {
				q.cuboid(m, a - w, y0 + w, b - w, a + w, y1 - w, b + w, edge);
			}
		}
		for (float a : xs) {
			for (float b : ys) {
				q.cuboid(m, a - w, b - w, z0 + w, a + w, b + w, z1 - w, edge);
			}
		}
	}
}
