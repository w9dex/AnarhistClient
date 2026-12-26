package asura.client.modules.impl.misc;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;

public final class CalculatorModule extends Module {
	public CalculatorModule() {
		super("Calculator", "Solves math typed in chat, Tab inserts the result", Category.MISC);
	}

	public static boolean active() {
		CalculatorModule m = ModuleManager.get(CalculatorModule.class);
		return m != null && m.enabled;
	}
}
