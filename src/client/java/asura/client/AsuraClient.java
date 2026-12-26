package asura.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import asura.Asura;
import asura.client.config.ConfigManager;
import asura.client.gui.ClickGuiScreen;
import asura.client.hud.HudManager;
import asura.client.modules.ModuleManager;
import asura.client.render.GuiBlur;
import asura.client.render.sdf.SdfPipelines;

public class AsuraClient implements ClientModInitializer {
	private static KeyMapping openGui;

	@Override
	public void onInitializeClient() {
		SdfPipelines.init();
		asura.client.render.world.BlockOverlayShaders.init();
		GuiBlur.init();
		Playtime.init();
		HudManager.init();
		ModuleManager.init();
		ConfigManager.init();

		openGui = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.asura.open_gui",
			InputConstants.KEY_RSHIFT,
			KeyMapping.Category.register(Asura.id("main"))));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (openGui.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new ClickGuiScreen());
				}
			}
		});
	}
}
