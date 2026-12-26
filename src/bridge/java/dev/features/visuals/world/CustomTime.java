package dev.features.visuals.world;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;

import java.util.List;

public class CustomTime extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Static: one time of day. Cycle: days pass as fast as you like", "Static", List.of("Static", "Cycle")));
    private final ModeSetting preset = add(new ModeSetting("Preset", "Asa: sunrise. Hiru: noon. Yuyake: sunset. Yoru: night. Custom: the slider",
        "Yuyake", List.of("Asa", "Hiru", "Yuyake", "Yoru", "Custom")).visibleWhen(() -> mode.is("Static")));
    private final NumberSetting time = add(new NumberSetting("Time", "In ticks, 0 is sunrise, 6000 noon, 12000 sunset, 18000 midnight", 12500, 0, 24000, 50)
        .visibleWhen(() -> mode.is("Static") && preset.is("Custom")));
    private final NumberSetting cycle = add(new NumberSetting("Day Length", "Seconds for a whole day", 60, 10, 600, 5).visibleWhen(() -> mode.is("Cycle")));

    private static volatile CustomTime instance;
    private double shown = -1;
    private long lastNanos;
    private double cycleTicks;

    public CustomTime() {
        super("CustomTime", "Your own time of day", Category.RENDER);
        instance = this;
    }

    @Override
    protected void onEnable() {
        shown = -1;
        lastNanos = 0;
    }

    private double target() {
        return switch (preset.get()) {
            case "Asa" -> 23200;
            case "Hiru" -> 6000;
            case "Yoru" -> 18000;
            case "Custom" -> time.get();
            default -> 12600;
        };
    }

    public static boolean active() {
        CustomTime module = instance;
        return module != null && module.isEnabled();
    }

    public static long ticks(long real) {
        CustomTime module = instance;
        if (module == null || !module.isEnabled()) return real;
        return module.compute(real);
    }

    private synchronized long compute(long real) {
        long now = System.nanoTime();
        double delta = lastNanos == 0 ? 0 : Math.min((now - lastNanos) / 1.0e9, 0.1);
        lastNanos = now;
        long day = Math.floorDiv(real, 24000L) * 24000L;
        if (mode.is("Cycle")) {
            cycleTicks = (cycleTicks + delta * 24000 / cycle.get()) % 24000;
            return day + (long) cycleTicks;
        }
        double target = target();
        if (shown < 0) shown = target;
        double diff = ((target - shown) % 24000 + 36000) % 24000 - 12000;
        shown = (shown + diff * Math.min(1, delta * 3) + 24000) % 24000;
        cycleTicks = shown;
        return day + (long) shown;
    }
}
