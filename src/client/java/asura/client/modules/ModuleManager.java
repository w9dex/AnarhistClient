package asura.client.modules;

import asura.client.modules.impl.bridge.SourceBridgeModule;

import asura.client.modules.impl.combat.SwapModule;
import asura.client.modules.impl.display.BindsModule;
import asura.client.modules.impl.display.CooldownsModule;
import asura.client.modules.impl.display.PotionsModule;
import asura.client.modules.impl.display.TargetHudModule;
import asura.client.modules.impl.display.WatermarkModule;
import asura.client.modules.impl.misc.CalculatorModule;
import asura.client.modules.impl.movement.AutoSprintModule;
import asura.client.modules.impl.render.AmbienceModule;
import asura.client.modules.impl.render.BlockOverlayModule;
import asura.client.modules.impl.render.ChinaHatModule;
import asura.client.modules.impl.render.FreeLookModule;
import asura.client.modules.impl.render.FullBrightModule;
import asura.client.modules.impl.render.ViewModelModule;
import asura.client.modules.impl.render.CrosshairModule;
import asura.client.modules.impl.render.NoRenderModule;
import asura.client.modules.impl.render.TotemEffectModule;
import asura.client.modules.impl.render.TrailsModule;
import asura.client.modules.impl.display.CoordsModule;
import asura.client.modules.impl.display.ArmorHudModule;
import asura.client.modules.impl.display.PickupHudModule;
import asura.client.modules.impl.misc.HelperModule;
import asura.client.modules.impl.misc.SoundsModule;
import asura.client.modules.impl.misc.CombatGuardModule;
import asura.client.modules.impl.display.NotificationsModule;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class ModuleManager {
	private static final List<Module> MODULES = new ArrayList<>();
	private static final List<Module> VIEW = Collections.unmodifiableList(MODULES);

	private ModuleManager() {
	}

	public static void init() {
		MODULES.clear();
		asura.client.hud.HudManager.clear();
		register(new AmbienceModule());
		register(new BlockOverlayModule());
		register(new ChinaHatModule());
		register(new CrosshairModule());
		register(new CalculatorModule());
		register(new FreeLookModule());
		register(new FullBrightModule());
		register(new ViewModelModule());
		register(new NoRenderModule());
		register(new TotemEffectModule());
		register(new TrailsModule());
		register(new AutoSprintModule());
		register(new BindsModule());
		register(new CooldownsModule());
		register(new PotionsModule());
		register(new SwapModule());
		register(new TargetHudModule());
		register(new WatermarkModule());
		register(new CoordsModule());
		register(new NotificationsModule());
		register(new ArmorHudModule());
		register(new PickupHudModule());
		register(new HelperModule());
		register(new SoundsModule());
		register(new CombatGuardModule());
		register(new SourceBridgeModule("NameTags", "Name plates from source client", Category.RENDER, "dev.features.visuals.esp.Nametags"));
		register(new SourceBridgeModule("ESP", "Entity ESP from source client", Category.RENDER, "dev.features.visuals.esp.ESP"));
		register(new SourceBridgeModule("Arrows", "Off-screen player arrows", Category.RENDER, "dev.features.visuals.esp.Arrows"));
		register(new SourceBridgeModule("ShulkerPreview", "Shulker contents preview", Category.DISPLAY, "dev.features.player.ShulkerPreview"));
		register(new SourceBridgeModule("TNTTimer", "TNT fuse timer", Category.RENDER, "dev.features.visuals.world.TNTTimer"));
		register(new SourceBridgeModule("InvokerSpheres", "Invoker sphere visuals", Category.RENDER, "dev.features.visuals.self.InvokerSpheres"));
		register(new SourceBridgeModule("FortniteDamage", "Damage number visuals", Category.RENDER, "dev.features.visuals.hit.FortniteDamage"));
		register(new SourceBridgeModule("TrapTimer", "Trap timer visuals", Category.RENDER, "dev.features.visuals.TrapTimer"));
		register(new SourceBridgeModule("ArrowPredict", "Projectile trajectory prediction", Category.RENDER, "dev.features.visuals.esp.ArrowPredict"));
		register(new SourceBridgeModule("Zoom", "Camera zoom", Category.RENDER, "dev.features.visuals.camera.Zoom"));
		register(new SourceBridgeModule("TargetESP", "Target highlighting", Category.RENDER, "dev.features.visuals.esp.TargetESP"));
		register(new SourceBridgeModule("JumpCircle", "Jump landing circles", Category.RENDER, "dev.features.visuals.world.JumpCircles"));
		register(new SourceBridgeModule("FastExp", "Fast experience bottle use", Category.PLAYER, "dev.features.player.FastEXP"));
		register(new SourceBridgeModule("AutoTool", "Automatic tool selection", Category.PLAYER, "dev.features.player.AutoTool"));
		register(new SourceBridgeModule("AutoTotem", "Automatic totem handling", Category.PLAYER, "dev.features.player.AutoTotem"));
		register(new SourceBridgeModule("AutoSwap", "Automatic item swap", Category.COMBAT, "dev.features.combat.AutoSwap"));
		register(new SourceBridgeModule("ItemScroller", "Inventory item scrolling", Category.PLAYER, "dev.features.player.ItemScroller"));
		register(new SourceBridgeModule("GuiMove", "Movement while GUI is open", Category.MOVEMENT, "dev.features.movement.GuiMove"));
		register(new SourceBridgeModule("ElytraSwap", "Elytra equipment swap", Category.MOVEMENT, "dev.features.movement.ElytraSwap"));
		register(new SourceBridgeModule("NoWeb", "Web movement adjustment", Category.MOVEMENT, "dev.features.movement.NoWeb"));
		register(new SourceBridgeModule("NoSlow", "Use slowdown adjustment", Category.MOVEMENT, "dev.features.movement.NoSlow"));
		register(new SourceBridgeModule("Freecam", "Detached camera", Category.RENDER, "dev.features.player.FreeCam"));
		register(new SourceBridgeModule("TriggerBot", "Automatic attack trigger", Category.COMBAT, "dev.features.combat.TriggerBot"));
		register(new SourceBridgeModule("AimAssist", "Aim assistance", Category.COMBAT, "dev.features.combat.AimAssist"));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.player == null) {
				return;
			}
			for (Module module : MODULES) {
				module.tick();
			}
		});
	}

	public static void register(Module module) {
		MODULES.add(module);
		MODULES.sort(Comparator.comparing(m -> m.name.toLowerCase()));
	}

	public static List<Module> all() {
		return VIEW;
	}

	public static List<Module> of(Category category) {
		List<Module> out = new ArrayList<>();
		for (Module module : MODULES) {
			if (module.category == category) {
				out.add(module);
			}
		}
		return out;
	}

	public static <T extends Module> T get(Class<T> type) {
		for (Module module : MODULES) {
			if (module.getClass() == type) {
				return type.cast(module);
			}
		}
		return null;
	}
}
