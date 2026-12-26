package asura.client.bind;

import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import asura.client.modules.impl.display.NotificationsModule;
import asura.client.modules.setting.BindSetting;
import asura.client.modules.setting.Setting;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;

public final class BindManager {
	private BindManager() {
	}

	public static void onKey(int key, int action) {
		if (key < 0 || key == InputConstants.UNKNOWN.getValue()) {
			return;
		}
		handleInput(false, key, action);
	}

	public static void onMouse(int button, int action) {
		if (button < 0) {
			return;
		}
		handleInput(true, button, action);
	}

	private static void handleInput(boolean mouse, int code, int action) {
		if (action != InputConstants.PRESS && action != InputConstants.RELEASE) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		boolean inWorld = mc.gui.screen() == null && mc.player != null;

		for (Module module : ModuleManager.all()) {
			if (action == InputConstants.PRESS && inWorld && module.enabled) {
				for (Setting<?> setting : module.settings) {
					if (setting instanceof BindSetting bs && (mouse ? bs.bind().matchesMouse(code) : bs.bind().matchesKeyboard(code))) {
						bs.fire();
					}
				}
			}
			Bind bind = module.bind;
			boolean matches = mouse ? bind.matchesMouse(code) : bind.matchesKeyboard(code);
			if (!matches) {
				continue;
			}
			if (bind.mode() == Bind.Mode.TOGGLE) {
				if (action == InputConstants.PRESS && inWorld) {
					module.toggle();
					NotificationsModule.push(module);
				}
			} else {
				if (action == InputConstants.PRESS && inWorld) {
					if (!module.enabled) {
						module.setEnabled(true);
						bind.setHeldActive(true);
						NotificationsModule.push(module);
					}
				} else if (action == InputConstants.RELEASE && bind.isHeldActive()) {
					bind.setHeldActive(false);
					module.setEnabled(false);
					NotificationsModule.push(module);
				}
			}
		}
	}
}
