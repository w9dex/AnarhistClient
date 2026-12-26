package dev.features.visuals.world;

import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;

/** A black hole in the sky with a glowing disc, bent light around it and a violet fog spiraling toward it. */
public class BlackholeFog extends PostFxModule {
    private final NumberSetting yaw = add(new NumberSetting("Yaw", "Which way the hole hangs", 140, 0, 360, 1));
    private final NumberSetting pitch = add(new NumberSetting("Pitch", "How high above the horizon", 22, 0, 85, 1));
    private final NumberSetting size = add(new NumberSetting("Size", "How big the core is", 0.09, 0.02, 0.3, 0.005));
    private final ColorSetting disc = add(new ColorSetting("Disc Color", "The glowing matter around the hole", 0xFFFFA24A));
    private final ColorSetting fog = add(new ColorSetting("Fog Color", "", 0xFF4A2A8C));
    private final NumberSetting density = add(new NumberSetting("Density", "How thick the fog is", 1, 0, 4, 0.05));
    private final NumberSetting spin = add(new NumberSetting("Spin", "How fast the disc and fog turn", 1, 0, 4, 0.05));
    private final NumberSetting lensing = add(new NumberSetting("Lensing", "How much the hole bends light", 1, 0, 3, 0.05));

    public BlackholeFog() {
        super("BlackholeFog", "A black hole in the sky: a glowing disc, bent light and violet fog spiraling into it", 42, "fx_blackhole", 10);
    }

    @Override
    protected boolean wanted() {
        return !SkyShader.replacesSky();
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, yaw.getFloat());
        slot(1, pitch.getFloat());
        slot(2, size.getFloat());
        slotColor(3, disc.getColor());
        slot(6, density.getFloat());
        slot(7, spin.getFloat());
        slot(8, lensing.getFloat());
        slotColor(9, fog.getColor());
    }
}
