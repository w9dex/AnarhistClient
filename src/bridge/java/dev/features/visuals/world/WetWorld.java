package dev.features.visuals.world;

import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;

/** In the rain the ground darkens and shines, puddles mirror the world and rain drops ring across them. */
public class WetWorld extends PostFxModule {
    private final NumberSetting strength = add(new NumberSetting("Strength", "How wet everything gets", 1, 0, 1.5, 0.05));
    private final BooleanSetting always = add(new BooleanSetting("Always", "Wet even without rain", false));
    private final NumberSetting puddles = add(new NumberSetting("Puddles", "How much of the ground is puddles", 1, 0, 2, 0.05));
    private final NumberSetting reflection = add(new NumberSetting("Reflection", "How clearly puddles mirror the world", 1, 0, 1.5, 0.05));
    private final NumberSetting ripples = add(new NumberSetting("Ripples", "Rings from rain drops in the puddles", 1, 0, 3, 0.05));

    public WetWorld() {
        super("WetWorld", "In the rain the ground shines, puddles mirror the world and rain drops ring across them", 22, "fx_wet", 11);
    }

    @Override
    protected void write(float partialTicks) {
        slot(0, strength.getFloat());
        slot(1, always.isEnabled() ? 1 : 0);
        slot(2, puddles.getFloat());
        slot(3, reflection.getFloat());
        slot(4, ripples.getFloat());
    }
}
