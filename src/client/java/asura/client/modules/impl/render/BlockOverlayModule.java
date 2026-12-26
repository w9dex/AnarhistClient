package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.setting.ColorSetting;
import asura.client.modules.setting.ModeSetting;
import asura.client.modules.setting.NumberSetting;
import asura.client.render.world.WorldQuads;
import java.util.function.Consumer;
import asura.client.render.world.BlockOverlayShaders;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class BlockOverlayModule extends Module {
	private final ModeSetting mode = add(new ModeSetting("Mode", "Shader", "Shader", "Strings"));
	private final ModeSetting shader = add(new ModeSetting("Shader", "Cloud", "Cloud", "Balatro", "Plasma"), () -> mode.index() == 0);
	private final ColorSetting color = add(new ColorSetting("Color", 0x8A7DFF));
	private final NumberSetting opacity = add(new NumberSetting("Opacity", 1.0, 0.0, 1.0, 0.05));
	private final NumberSetting fill = add(new NumberSetting("Fill", 0.6, 0.0, 1.0, 0.05));
	private final NumberSetting width = add(new NumberSetting("Line Width", 1.1, 0.1, 5.0, 0.1));
	private final NumberSetting waveSpeed = add(new NumberSetting("Wave Speed", 1.2, 0.1, 5.0, 0.1), () -> mode.index() == 0);
	private final NumberSetting waveScale = add(new NumberSetting("Wave Scale", 1.0, 1.0, 3.0, 0.1), () -> mode.index() == 0);
	private final NumberSetting glow = add(new NumberSetting("Glow", 1.0, 0.0, 5.0, 0.1), () -> mode.index() == 0);
	private final NumberSetting speed = add(new NumberSetting("Line Speed", 1.4, 0.1, 5.0, 0.1), () -> mode.index() == 1);
	private final NumberSetting jitter = add(new NumberSetting("Jitter", 0.55, 0.0, 1.5, 0.05), () -> mode.index() == 1);
	private final NumberSetting smooth = add(new NumberSetting("Smooth", 0.25, 0.05, 0.6, 0.01));

	private AABB shown;
	private float fade;
	private long seed = 1, last = System.nanoTime();

	public BlockOverlayModule() {
		super("BlockOverlay", "Animated highlight of the targeted block", Category.RENDER);
		WorldQuads.register(this::paint);
		// registered after the quads, shares the box computed in paint()
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			if (!enabled || shown == null || mode.index() != 0) {
				return;
			}
			Vec3 cam = context.levelState().cameraRenderState.pos;
			AABB box = shown.move(-cam.x, -cam.y, -cam.z);
			float alpha = opacity.getFloat() * fade;
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), BlockOverlayShaders.get(shader.index()),
				(pose, buffer) -> shaderFaces(pose, buffer, box, alpha));
		});
	}

	private void shaderFaces(PoseStack.Pose pose, VertexConsumer buffer, AABB box, float alpha) {
		int argb = WorldQuads.alpha(0xFF000000 | color.getRgb(), alpha);
		int time = (int) (System.currentTimeMillis() % 300000L / 10);
		float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
		for (int face = 0; face < 6; face++) {
			for (float[] p : uv) {
				Vec3 v = point(box, face, p[0], p[1], 0);
				// the order of calls does not matter, but every element of the format must be set
				buffer.addVertex(pose, (float) v.x, (float) v.y, (float) v.z)
					.setColor(argb)
					.setUv(p[0], p[1])
					.setUv1((int) (fill.getFloat() * 1000), (int) (glow.getFloat() * 1000))
					.setUv2(time, (int) (waveScale.getFloat() * 1000))
					.setNormal(width.getFloat() / 5f, waveSpeed.getFloat() / 5f, 0);
			}
		}
	}

	private Consumer<WorldQuads> paint(Vec3 cam) {
		float dt = Math.min((System.nanoTime() - last) / 1e9f, 0.1f);
		last = System.nanoTime();
		if (!enabled || mc.level == null || mc.player == null) {
			shown = null;
			fade = 0;
			return null;
		}
		AABB target = null;
		if (mc.player.pick(6.0, 1.0f, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			var state = mc.level.getBlockState(hit.getBlockPos());
			var shape = state.getShape(mc.level, hit.getBlockPos());
			if (!state.isAir() && !shape.isEmpty()) {
				target = shape.bounds().move(hit.getBlockPos()).inflate(0.002);
				seed = hit.getBlockPos().asLong();
			}
		}
		double k = 1 - Math.pow(1 - smooth.getFloat(), dt * 60);
		if (target != null) {
			shown = shown == null ? target : new AABB(
				Mth.lerp(k, shown.minX, target.minX), Mth.lerp(k, shown.minY, target.minY),
				Mth.lerp(k, shown.minZ, target.minZ), Mth.lerp(k, shown.maxX, target.maxX),
				Mth.lerp(k, shown.maxY, target.maxY), Mth.lerp(k, shown.maxZ, target.maxZ));
			fade += (float) ((1 - fade) * k);
		} else {
			fade -= fade * Math.min(1f, dt * 12f);
			if (fade < 0.02f) {
				shown = null;
			}
		}
		if (shown == null) {
			return null;
		}
		AABB box = shown.move(-cam.x, -cam.y, -cam.z);
		float alpha = opacity.getFloat() * fade;
		return q -> draw(q, box, alpha);
	}

	private void draw(WorldQuads q, AABB box, float alpha) {
		int rgb = 0xFF000000 | color.getRgb();
		int line = WorldQuads.alpha(rgb, alpha);
		if (mode.index() == 1) {
			for (int face = 0; face < 6; face++) {
				q.quad(WorldQuads.alpha(rgb, alpha * fill.getFloat() * 0.78f), point(box, face, 0, 0, 0), point(box, face, 1, 0, 0),
					point(box, face, 1, 1, 0), point(box, face, 0, 1, 0));
				strands(q, box, face, line);
			}
		}
		double w = width.getFloat() * 0.004;
		for (int a = 0; a <= 1; a++) {
			for (int b = 0; b <= 1; b++) {
				double x = a == 0 ? box.minX : box.maxX, y = a == 0 ? box.minY : box.maxY;
				double y2 = b == 0 ? box.minY : box.maxY, z = b == 0 ? box.minZ : box.maxZ;
				cuboid(q, new AABB(box.minX - w, y - w, z - w, box.maxX + w, y + w, z + w), line);
				cuboid(q, new AABB(x - w, box.minY - w, z - w, x + w, box.maxY + w, z + w), line);
				cuboid(q, new AABB(x - w, y2 - w, box.minZ - w, x + w, y2 + w, box.maxZ + w), line);
			}
		}
	}

	private void strands(WorldQuads q, AABB box, int face, int argb) {
		double t = System.currentTimeMillis() % 100000L / 1000.0 * speed.getFloat();
		double bend = 0.06 + jitter.getFloat() * 0.2;
		for (int i = 0; i < 5; i++) {
			int key = face * 1000 + i * 53;
			int adj = (face / 2 * 2 + 2 + i % 4) % 6;
			double phase = t * (0.95 + rand(key + 1) * 0.55) + i * 0.83 + face * 1.11;
			Vec3 start = point(box, face, 0.27 + rand(key + 3) * 0.46, 0.27 + rand(key + 4) * 0.46, 0.0015);
			Vec3 end = point(box, adj, 0.27 + rand(key + 5) * 0.46, 0.27 + rand(key + 6) * 0.46, 0.0015);
			double e = 0.5 + Math.sin(phase * 1.37 + rand(key + 2) * 6.28) * 0.38;
			double[] p = {Mth.lerp(e, box.minX, box.maxX), Mth.lerp(e, box.minY, box.maxY), Mth.lerp(e, box.minZ, box.maxZ)};
			fix(p, box, face);
			fix(p, box, adj);
			Vec3 pivot = new Vec3(p[0], p[1], p[2]);
			ribbon(q, start, pivot, face, bend * Math.sin(phase * 1.9 + rand(key + 8) * 6.28), argb);
			ribbon(q, pivot, end, adj, bend * Math.cos(phase * 1.7 + rand(key + 10) * 6.28), argb);
		}
	}

	private static void ribbon(WorldQuads q, Vec3 a, Vec3 d, int face, double bend, int argb) {
		Vec3 side = face < 2 ? new Vec3(1, 0, -0.55) : face < 4 ? new Vec3(1, -0.55, 0) : new Vec3(0, -0.55, 1);
		Vec3 normal = face < 2 ? new Vec3(0, 1, 0) : face < 4 ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
		Vec3 b = a.lerp(d, 0.35).add(side.scale(bend));
		Vec3 c = a.lerp(d, 0.7).subtract(side.scale(bend * 0.65));
		Vec3 prev = a;
		for (int i = 1; i <= 18; i++) {
			double t = i / 18.0, u = 1 - t;
			Vec3 next = a.scale(u * u * u).add(b.scale(3 * u * u * t)).add(c.scale(3 * u * t * t)).add(d.scale(t * t * t));
			Vec3 w = normal.cross(next.subtract(prev)).normalize().scale(0.0025);
			q.quad(argb, prev.add(w), prev.subtract(w), next.subtract(w), next.add(w));
			prev = next;
		}
	}

	// faces: 0 top, 1 bottom, 2 -Z, 3 +Z, 4 -X, 5 +X
	private static void fix(double[] p, AABB b, int face) {
		switch (face) {
			case 0 -> p[1] = b.maxY;
			case 1 -> p[1] = b.minY;
			case 2 -> p[2] = b.minZ;
			case 3 -> p[2] = b.maxZ;
			case 4 -> p[0] = b.minX;
			default -> p[0] = b.maxX;
		}
	}

	private static Vec3 point(AABB b, int face, double u, double v, double inset) {
		double x = Mth.lerp(u, b.minX, b.maxX), y = Mth.lerp(v, b.minY, b.maxY);
		return switch (face) {
			case 0 -> new Vec3(x, b.maxY - inset, Mth.lerp(v, b.minZ, b.maxZ));
			case 1 -> new Vec3(x, b.minY + inset, Mth.lerp(v, b.minZ, b.maxZ));
			case 2 -> new Vec3(x, y, b.minZ + inset);
			case 3 -> new Vec3(x, y, b.maxZ - inset);
			case 4 -> new Vec3(b.minX + inset, y, Mth.lerp(u, b.minZ, b.maxZ));
			default -> new Vec3(b.maxX - inset, y, Mth.lerp(u, b.minZ, b.maxZ));
		};
	}

	private static void cuboid(WorldQuads q, AABB box, int argb) {
		for (int f = 0; f < 6; f++) {
			q.quad(argb, point(box, f, 0, 0, 0), point(box, f, 1, 0, 0), point(box, f, 1, 1, 0), point(box, f, 0, 1, 0));
		}
	}

	private double rand(int salt) {
		long x = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
		x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
		x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
		return ((x ^ (x >>> 31)) & 0xFFFFFF) / (double) 0x1000000;
	}
}
