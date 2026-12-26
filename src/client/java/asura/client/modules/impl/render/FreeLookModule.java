package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import net.minecraft.client.CameraType;

public final class FreeLookModule extends Module {
	private boolean looking;
	private float yaw, pitch;
	private CameraType previous;

	public FreeLookModule() {
		super("FreeLook", "Look around without turning your character (set a bind)", Category.RENDER);
	}

	public static FreeLookModule active() {
		FreeLookModule m = ModuleManager.get(FreeLookModule.class);
		return m != null && m.enabled && m.looking ? m : null;
	}

	@Override
	protected void onTick() {
		if (!looking && mc.player != null) {
			yaw = mc.player.getYRot();
			pitch = mc.player.getXRot();
			previous = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			looking = true;
		}
	}

	@Override
	protected void onDisable() {
		if (looking) {
			mc.options.setCameraType(previous);
			looking = false;
		}
	}

	public void look(double dx, double dy) {
		yaw += (float) dx * 0.15f;
		pitch = Math.max(-90f, Math.min(90f, pitch + (float) dy * 0.15f));
	}

	public float yaw() {
		return yaw;
	}

	public float pitch() {
		return pitch;
	}
}
