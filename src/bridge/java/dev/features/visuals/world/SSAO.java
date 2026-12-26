package dev.features.visuals.world;

import dev.core.module.setting.NumberSetting;

public class SSAO extends PostFxModule {
    private final NumberSetting strength = add(new NumberSetting("Strength", "How dark the shade is", 1, 0, 2, 0.05));
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far around a point is checked, in blocks", 1, 0.3, 3, 0.05));

    public SSAO() {
        super("SSAO", "Soft shade in corners, joints and under things", 10, "fx_ssao", 4);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, strength.getFloat());
        slot(1, radius.getFloat());
    }
}
