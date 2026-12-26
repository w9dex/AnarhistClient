package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import asura.client.modules.setting.ColorSetting;
import asura.client.modules.setting.NumberSetting;
import asura.client.render.world.Ghost;
import asura.client.render.world.WorldQuads;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class TotemEffectModule extends Module {
	private record Soul(Ghost pose, Object world) {
	}

	private static final int SPARKS = 60;

	private final NumberSetting height = add(new NumberSetting("Height", 2.0, 0.5, 5.0, 0.1));
	private final NumberSetting duration = add(new NumberSetting("Duration", 2.0, 0.5, 5.0, 0.1));
	private final NumberSetting opacity = add(new NumberSetting("Opacity", 0.4, 0.05, 1.0, 0.05));
	private final ColorSetting color = add(new ColorSetting("Color", 0x8A7DFF));
	private final List<Soul> souls = new ArrayList<>();

	public TotemEffectModule() {
		super("TotemEffect", "Soul rising after a totem pop", Category.RENDER);
		WorldQuads.register(this::paint);
	}

	public static void onTotem(AbstractClientPlayer p) {
		TotemEffectModule mod = ModuleManager.get(TotemEffectModule.class);
		if (mod != null && mod.enabled && !p.isInvisible() && !p.isSpectator()) {
			mod.souls.add(new Soul(Ghost.of(p), p.level()));
		}
	}

	private Consumer<WorldQuads> paint(Vec3 cam) {
		long now = System.nanoTime();
		long life = (long) (duration.getFloat() * 1e9);
		souls.removeIf(s -> s.world() != mc.level || now - s.pose().born() >= life);
		if (!enabled || souls.isEmpty()) {
			return null;
		}
		List<Soul> copy = List.copyOf(souls);
		int argb = 0xFF000000 | color.getRgb();
		return q -> {
			for (Soul soul : copy) {
				Ghost g = soul.pose();
				float t = Math.clamp((now - g.born()) / (float) life, 0f, 1f);
				float rise = height.getFloat() * (1f - (1f - t) * (1f - t));
				float fade = Math.min(1f, (1f - t) * 2f);
				double x = g.x() - cam.x, y = g.y() + rise - cam.y, z = g.z() - cam.z;
				g.draw(q, x, y, z, argb, opacity.getFloat() * fade);
				if (t > 0.4f) {
					sparks(q, x, y, z, (t - 0.4f) / 0.6f, argb, g.born());
				}
			}
		};
	}

	private void sparks(WorldQuads q, double x, double y, double z, float t, int argb, long seed) {
		Random random = new Random(seed);
		for (int i = 0; i < SPARKS; i++) {
			float ox = random.nextFloat() - 0.5f, oy = random.nextFloat() * 1.9f, oz = random.nextFloat() - 0.5f;
			float delay = random.nextFloat() * 0.6f, speed = 0.4f + random.nextFloat();
			float age = (t - delay) / (1f - delay);
			if (age <= 0 || age >= 1) {
				continue;
			}
			float size = 0.045f * (1f - age);
			Matrix4f m = new Matrix4f().translate((float) x + ox * (0.7f + age * 0.6f),
				(float) y + oy + age * speed, (float) z + oz * (0.7f + age * 0.6f));
			q.cuboid(m, -size, -size, -size, size, size, size, WorldQuads.alpha(argb, opacity.getFloat() * 2f * (1f - age)));
		}
	}
}
