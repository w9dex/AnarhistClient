package dev.features.visuals.world;

import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;

public class NightSky extends PostFxModule {
    private final NumberSetting stars = add(new NumberSetting("Stars", "How bright the stars are", 1, 0, 2, 0.05));
    private final NumberSetting twinkle = add(new NumberSetting("Twinkle", "How much the stars twinkle", 1, 0, 1, 0.05));
    private final NumberSetting milkyWay = add(new NumberSetting("Milky Way", "How bright the milky way is", 1, 0, 2, 0.05));
    private final NumberSetting aurora = add(new NumberSetting("Aurora", "How bright the aurora is", 1, 0, 2, 0.05));
    private final NumberSetting auroraSpeed = add(new NumberSetting("Aurora Speed", "How fast the aurora moves", 0.6, 0.05, 2, 0.05));
    private final ColorSetting auroraLow = add(new ColorSetting("Aurora Low", "The color at the bottom of the curtains", 0xFF3DFF9A));
    private final ColorSetting auroraHigh = add(new ColorSetting("Aurora High", "The color at the top of the curtains", 0xFFB45CFF));
    private final BooleanSetting moon = add(new BooleanSetting("Moon", "A big moon with craters and a halo", true));
    private final NumberSetting fallingStars = add(new NumberSetting("Falling Stars", "How bright the falling stars are", 1, 0, 2, 0.05));

    public NightSky() {
        super("NightSky", "Stars, the milky way, a big moon, falling stars and the aurora at night", 18, "fx_sky", 0);
    }

    @Override
    protected boolean wanted() {
        return !SkyShader.replacesSky();
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, stars.getFloat());
        slot(1, milkyWay.getFloat());
        slot(2, aurora.getFloat());
        slot(3, moon.isEnabled() ? 1 : 0);
        slot(4, fallingStars.getFloat());
        slot(5, auroraSpeed.getFloat());
        slotColor(6, auroraLow.getColor());
        slotColor(9, auroraHigh.getColor());
        slot(12, twinkle.getFloat());
    }
}
