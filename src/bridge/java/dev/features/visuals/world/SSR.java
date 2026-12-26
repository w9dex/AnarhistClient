package dev.features.visuals.world;

import dev.core.module.setting.NumberSetting;

public class SSR extends PostFxModule {
    private final NumberSetting water = add(new NumberSetting("Water", "How much the water reflects", 1, 0, 1, 0.05));
    private final NumberSetting waves = add(new NumberSetting("Waves", "How much the waves bend the reflection", 1, 0, 3, 0.05));
    private final NumberSetting glossy = add(new NumberSetting("Glossy", "How much smooth surfaces reflect", 0.4, 0, 1, 0.05));
    private final NumberSetting wet = add(new NumberSetting("Wet In Rain", "How much the ground reflects in rain", 1, 0, 1, 0.05));
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far a reflection is traced, in blocks", 48, 8, 128, 1));

    public SSR() {
        super("SSR", "Reflections on water, smooth surfaces and wet ground", 20, "fx_ssr", 5);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, water.getFloat());
        slot(1, glossy.getFloat());
        slot(2, waves.getFloat());
        slot(3, wet.getFloat());
        slot(4, distance.getFloat());
    }
}
