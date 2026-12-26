package dev.features.visuals.world;

import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;

public class Caustics extends PostFxModule {
    private final NumberSetting strength = add(new NumberSetting("Strength", "How bright the light lines are", 1, 0, 3, 0.05));
    private final NumberSetting scale = add(new NumberSetting("Scale", "How fine the pattern is", 0.6, 0.15, 2, 0.05));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast the water moves", 1, 0.1, 3, 0.05));
    private final NumberSetting shafts = add(new NumberSetting("Shafts", "Shafts of light under water", 0.6, 0, 2, 0.05));
    private final ColorSetting color = add(new ColorSetting("Color", "The color of the light", 0xFFBFF6FF));

    public Caustics() {
        super("Caustics", "Dancing light under water and swaying light shafts", 25, "fx_caustics", 3);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, strength.getFloat());
        slot(1, scale.getFloat());
        slot(2, speed.getFloat());
        slot(3, shafts.getFloat());
        slotColor(4, color.getColor());
    }
}
