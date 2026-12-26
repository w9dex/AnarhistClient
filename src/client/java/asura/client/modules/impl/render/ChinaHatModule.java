package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.setting.BooleanSetting;
import asura.client.modules.setting.ColorSetting;
import asura.client.modules.setting.NumberSetting;
import asura.client.render.world.WorldQuads;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class ChinaHatModule extends Module {
	private static final int SEGMENTS = 32;

	private final BooleanSetting self = add(new BooleanSetting("Self", true));
	private final BooleanSetting others = add(new BooleanSetting("Others", false));
	private final NumberSetting radius = add(new NumberSetting("Radius", 0.55, 0.2, 1.2, 0.05));
	private final NumberSetting height = add(new NumberSetting("Height", 0.3, 0.05, 0.8, 0.05));
	private final NumberSetting opacity = add(new NumberSetting("Opacity", 0.6, 0.1, 1.0, 0.05));
	private final ColorSetting color = add(new ColorSetting("Color", 0x8A7DFF));

	public ChinaHatModule() {
		super("ChinaHat", "Cone hat above players", Category.RENDER);
		WorldQuads.register(this::paint);
	}

	private Consumer<WorldQuads> paint(Vec3 cam) {
		if (!enabled || mc.level == null || mc.player == null) {
			return null;
		}
		float tick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		List<Vec3> heads = new ArrayList<>();
		for (AbstractClientPlayer player : mc.level.players()) {
			boolean me = player == mc.player;
			if (!(me ? self.get() : others.get()) || player.isInvisible() || player.isSpectator()) {
				continue;
			}
			if (me && mc.options.getCameraType().isFirstPerson()) {
				continue;
			}
			heads.add(player.getPosition(tick).add(0, player.getBbHeight(), 0).subtract(cam));
		}
		if (heads.isEmpty()) {
			return null;
		}
		return q -> {
			for (Vec3 head : heads) {
				draw(q, new Matrix4f().translate((float) head.x, (float) head.y, (float) head.z));
			}
		};
	}

	private void draw(WorldQuads q, Matrix4f m) {
		float r = radius.getFloat(), h = height.getFloat();
		int argb = 0xFF000000 | color.getRgb();
		int fill = WorldQuads.alpha(argb, opacity.getFloat());
		int under = WorldQuads.alpha(WorldQuads.mix(argb, 0xFF000000, 0.25f), opacity.getFloat());
		float inner = Math.max(0, r - 0.015f);
		for (int i = 0; i < SEGMENTS; i++) {
			double a = 2 * Math.PI * i / SEGMENTS, b = 2 * Math.PI * (i + 1) / SEGMENTS;
			float cx = (float) Math.cos(a), cz = (float) Math.sin(a), nx = (float) Math.cos(b), nz = (float) Math.sin(b);
			q.quad(m, fill, r * cx, 0, r * cz, r * nx, 0, r * nz, 0, h, 0, 0, h, 0);
			q.quad(m, under, 0, 0, 0, r * cx, 0, r * cz, r * nx, 0, r * nz, 0, 0, 0);
			q.quad(m, argb, inner * cx, 0.004f, inner * cz, r * cx, 0.004f, r * cz, r * nx, 0.004f, r * nz, inner * nx, 0.004f, inner * nz);
			q.quad(m, argb, r * cx, -0.008f, r * cz, r * nx, -0.008f, r * nz, r * nx, 0.012f, r * nz, r * cx, 0.012f, r * cz);
		}
	}
}
