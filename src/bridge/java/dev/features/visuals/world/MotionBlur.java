package dev.features.visuals.world;

import dev.core.module.setting.NumberSetting;

public class MotionBlur extends PostFxModule {
    private final NumberSetting strength = add(new NumberSetting("Strength", "How long the blur is", 1, 0.1, 2, 0.05));
    private final NumberSetting boost = add(new NumberSetting("Speed Boost", "More blur when moving fast", 1, 0, 3, 0.05));

    public MotionBlur() {
        super("MotionBlur", "Blur along the motion of each pixel, strongest when flying", 70, "fx_motion", 7);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, strength.getFloat());
        slot(1, boost.getFloat());
    }
}
