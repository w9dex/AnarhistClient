package dev.features.visuals.world;

import dev.features.visuals.esp.Glow;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;

public class AtmosphericFog extends PostFxModule {
    private final NumberSetting density = add(new NumberSetting("Density", "How thick the fog is", 1, 0, 4, 0.05));
    private final NumberSetting height = add(new NumberSetting("Height", "The height the fog lies at", 64, 0, 200, 1));
    private final NumberSetting falloff = add(new NumberSetting("Falloff", "How fast the fog thins upward", 12, 2, 60, 1));
    private final NumberSetting sunGlow = add(new NumberSetting("Sun Glow", "How the fog lights up toward the sun", 1, 0, 2, 0.05));
    private final NumberSetting mist = add(new NumberSetting("Ground Mist", "Mist drifting along the ground", 0.6, 0, 2, 0.05));
    private final ColorSetting tint = add(new ColorSetting("Tint", "A color for the fog", 0xFFB8C8E8));
    private final NumberSetting tintAmount = add(new NumberSetting("Tint Amount", "How much the tint replaces the sky color", 0, 0, 1, 0.05));

    public AtmosphericFog() {
        super("AtmosphericFog", "Height fog in the valleys with sun glow and drifting ground mist", 40, "fx_fog", 1);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, density.getFloat());
        slot(1, height.getFloat());
        slot(2, falloff.getFloat());
        slot(3, sunGlow.getFloat());
        slot(4, mist.getFloat());
        slotColor(5, tint.getColor());
        slot(8, tintAmount.getFloat());
    }
}
