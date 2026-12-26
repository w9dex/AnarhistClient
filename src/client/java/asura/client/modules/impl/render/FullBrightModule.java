package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;

public final class FullBrightModule extends Module {
	public FullBrightModule() {
		super("FullBright", "Maximum brightness", Category.RENDER);
	}

	public static boolean active() {
		FullBrightModule m = ModuleManager.get(FullBrightModule.class);
		return m != null && m.enabled;
	}
}
