package dev.features.visuals.world;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;

import java.util.List;

public class CustomWeather extends Module {
    private final ModeSetting mode = add(new ModeSetting("Weather", "", "Clear", List.of("Clear", "Rain", "Thunder")));
    private final NumberSetting strength = add(new NumberSetting("Strength", "How heavy the rain is", 1, 0.1, 1, 0.05).visibleWhen(() -> !mode.is("Clear")));

    private static volatile CustomWeather instance;

    public CustomWeather() {
        super("CustomWeather", "Your own weather", Category.RENDER);
        instance = this;
    }

    public static boolean active() {
        CustomWeather module = instance;
        return module != null && module.isEnabled();
    }

    public static float rain() {
        CustomWeather module = instance;
        return module.mode.is("Clear") ? 0 : module.strength.getFloat();
    }

    public static float thunder() {
        return instance.mode.is("Thunder") ? 1 : 0;
    }
}
