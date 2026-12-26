package dev.features.pizza.legitbot;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;

public class Wallbang extends Module {
    private final NumberSetting maxWall = add(new NumberSetting("Max Wall", "How much wall in blocks a shot may go through", 0.6, 0.1, 3, 0.1));

    public Wallbang() {
        super("Wallbang", "AimBot and Trigger also shoot through thin walls and corners", Category.LEGITBOT);
    }

    public static double allowed() {
        Wallbang module = Ruhtles.MODULES.get(Wallbang.class);
        return module != null && module.isEnabled() ? module.maxWall.get() : 0;
    }
}
