package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.setting.BooleanSetting;
import asura.client.modules.setting.ColorSetting;
import asura.client.modules.setting.NumberSetting;
import asura.client.render.world.Ghost;
import asura.client.render.world.WorldQuads;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.phys.Vec3;

public final class TrailsModule extends Module {
	private final NumberSetting interval = add(new NumberSetting("Interval", 0.2, 0.05, 1.0, 0.05));
	private final NumberSetting life = add(new NumberSetting("Life", 1.0, 0.2, 3.0, 0.1));
	private final NumberSetting opacity = add(new NumberSetting("Opacity", 0.25, 0.05, 1.0, 0.05));
	private final BooleanSetting firstPerson = add(new BooleanSetting("First Person", true));
	private final ColorSetting color = add(new ColorSetting("Color", 0x8A7DFF));

	private final ArrayDeque<Ghost> ghosts = new ArrayDeque<>();
	private Object world;

	public TrailsModule() {
		super("Trails", "Fading copies of your model", Category.RENDER);
		WorldQuads.register(this::paint);
	}

	private long lifeNanos() {
		return (long) (life.getFloat() * 1e9);
	}

	@Override
	protected void onDisable() {
		ghosts.clear();
	}

	@Override
	protected void onTick() {
		var p = mc.player;
		if (mc.level != world) {
			ghosts.clear();
			world = mc.level;
		}
		if (p == null || mc.isPaused()) {
			return;
		}
		long now = System.nanoTime();
		ghosts.removeIf(g -> now - g.born() > lifeNanos());
		if (p.isSpectator() || p.isInvisible()) {
			return;
		}
		Ghost last = ghosts.peekLast();
		if (last != null) {
			if (now - last.born() < (long) (interval.getFloat() * 1e9)) {
				return;
			}
			double dx = p.getX() - last.x(), dy = p.getY() - last.y(), dz = p.getZ() - last.z();
			if (dx * dx + dy * dy + dz * dz < 0.25) {
				return;
			}
		} else if (p.walkAnimation.speed(1f) < 0.05f && p.onGround()) {
			return;
		}
		ghosts.addLast(Ghost.of(p));
	}

	private Consumer<WorldQuads> paint(Vec3 cam) {
		if (!enabled || mc.level == null || mc.level != world || ghosts.isEmpty()) {
			return null;
		}
		boolean first = mc.options.getCameraType().isFirstPerson();
		if (first && !firstPerson.get()) {
			return null;
		}
		List<Ghost> copy = List.copyOf(ghosts);
		long now = System.nanoTime();
		return q -> {
			for (Ghost g : copy) {
				float fade = 1f - (now - g.born()) / (float) lifeNanos();
				double dx = g.x() - cam.x, dy = g.y() - cam.y, dz = g.z() - cam.z;
				if (fade <= 0 || first && dx * dx + dz * dz < 1.2 && dy > -2.4 && dy < 0.6) {
					continue;
				}
				g.draw(q, dx, dy, dz, 0xFF000000 | color.getRgb(), opacity.getFloat() * fade);
			}
		};
	}
}
