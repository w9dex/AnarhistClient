package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import asura.client.modules.setting.NumberSetting;

public final class ViewModelModule extends Module {
	private final NumberSetting rightX = add(new NumberSetting("Right X", 0, -1, 1, 0.05));
	private final NumberSetting rightY = add(new NumberSetting("Right Y", 0, -1, 1, 0.05));
	private final NumberSetting rightZ = add(new NumberSetting("Right Z", 0, -1, 1, 0.05));
	private final NumberSetting rightSize = add(new NumberSetting("Right Size", 1, 0.2, 2, 0.05));
	private final NumberSetting leftX = add(new NumberSetting("Left X", 0, -1, 1, 0.05));
	private final NumberSetting leftY = add(new NumberSetting("Left Y", 0, -1, 1, 0.05));
	private final NumberSetting leftZ = add(new NumberSetting("Left Z", 0, -1, 1, 0.05));
	private final NumberSetting leftSize = add(new NumberSetting("Left Size", 1, 0.2, 2, 0.05));

	public ViewModelModule() {
		super("ViewModel", "Position and size of first person hands", Category.RENDER);
	}

	public static ViewModelModule active() {
		ViewModelModule m = ModuleManager.get(ViewModelModule.class);
		return m != null && m.enabled ? m : null;
	}

	/** x, y, z, size */
	public float[] values(boolean leftArm) {
		return leftArm
			? new float[]{leftX.getFloat(), leftY.getFloat(), leftZ.getFloat(), leftSize.getFloat()}
			: new float[]{rightX.getFloat(), rightY.getFloat(), rightZ.getFloat(), rightSize.getFloat()};
	}
}
