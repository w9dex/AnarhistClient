package dev.features.visuals.world;

import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.NumberSetting;

public class VolumetricLight extends PostFxModule {
    private final NumberSetting strength = add(new NumberSetting("Strength", "How bright the beams are", 0.8, 0, 3, 0.05));
    private final NumberSetting length = add(new NumberSetting("Length", "How long the beams are", 0.7, 0.2, 1, 0.05));
    private final NumberSetting dust = add(new NumberSetting("Dust", "Dust drifting in the beams", 0.4, 0, 1, 0.05));
    private final ColorSetting tint = add(new ColorSetting("Tint", "A color for the light", 0xFFFFE0B0));
    private final NumberSetting tintAmount = add(new NumberSetting("Tint Amount", "How much the tint replaces the sun color", 0, 0, 1, 0.05));

    public VolumetricLight() {
        super("VolumetricLight", "Beams of sun and moon light through leaves, hills and caves", 50, "fx_rays", 2);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, strength.getFloat());
        slot(1, length.getFloat());
        slot(2, dust.getFloat());
        slotColor(3, tint.getColor());
        slot(6, tintAmount.getFloat());
    }
}
