package asura.client.modules.impl.render;

import asura.client.modules.Category;
import asura.client.modules.Module;
import asura.client.modules.ModuleManager;
import asura.client.modules.setting.BooleanSetting;
import asura.client.modules.setting.NumberSetting;

public final class NoRenderModule extends Module {
	private final BooleanSetting particles = add(new BooleanSetting("Particles", true));
	private final BooleanSetting weather = add(new BooleanSetting("Weather", true));
	private final BooleanSetting clouds = add(new BooleanSetting("Clouds", true));
	private final NumberSetting entityDistance = add(new NumberSetting("Entity Distance", 0, 0, 128, 16));
	private final NumberSetting blockDistance = add(new NumberSetting("Block Entity Distance", 0, 0, 128, 16));

	public NoRenderModule() {
		super("NoRender", "Hides effects that cost FPS", Category.RENDER);
	}

	private static NoRenderModule active() {
		NoRenderModule m = ModuleManager.get(NoRenderModule.class);
		return m != null && m.enabled ? m : null;
	}

	public static boolean noParticles() {
		NoRenderModule m = active();
		return m != null && m.particles.get();
	}

	public static boolean noWeather() {
		NoRenderModule m = active();
		return m != null && m.weather.get();
	}

	public static boolean noClouds() {
		NoRenderModule m = active();
		return m != null && m.clouds.get();
	}

	/** 0 = unlimited. */
	public static int entityDistance() {
		NoRenderModule m = active();
		return m == null ? 0 : m.entityDistance.getInt();
	}

	public static int blockDistance() {
		NoRenderModule m = active();
		return m == null ? 0 : m.blockDistance.getInt();
	}
}
