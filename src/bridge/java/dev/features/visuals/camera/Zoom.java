package dev.features.visuals.camera;

import dev.core.event.game.MouseScrollEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;

public class Zoom extends Module {
    private final NumberSetting level = add(new NumberSetting("Zoom", "How many times closer", 4, 1.5, 20, 0.5));
    private final BooleanSetting scroll = add(new BooleanSetting("Scroll", "The scroll wheel zooms further in or out", true));
    private final BooleanSetting smooth = add(new BooleanSetting("Smooth Camera", "Cinematic mouse while zoomed", false));

    private static volatile Zoom instance;
    private static float current = 1;
    private static long lastNanos;
    private float scrollLevel;
    private boolean turnedSmooth;

    @Override
    public boolean savesEnabledState() {
        return false;
    }

    public Zoom() {
        super("Zoom", "Smooth zoom", Category.RENDER);
        instance = this;
        bindMode.set("Hold");
    }

    @Override
    protected void onEnable() {
        scrollLevel = level.getFloat();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null) return;
        turnedSmooth = smooth.isEnabled() && !mc.options.smoothCamera;
        if (turnedSmooth) mc.options.smoothCamera = true;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (turnedSmooth && mc != null && mc.options != null) mc.options.smoothCamera = false;
        turnedSmooth = false;
    }

    public static float factor() {
        return Math.max(1, current);
    }

    public static float fov(float fov) {
        Zoom module = instance;
        long now = System.nanoTime();
        float delta = lastNanos == 0 ? 0 : Math.min((now - lastNanos) / 1.0e9f, 0.1f);
        lastNanos = now;
        float target = module != null && module.isEnabled() ? module.scrollLevel : 1;
        double from = Math.log(Math.max(1, current));
        double to = Math.log(target);
        current = (float) Math.exp(from + (to - from) * (1 - Math.exp(-delta * 12)));
        if (Math.abs(current - 1) < 0.002f) current = 1;
        return current <= 1 ? fov : fov / current;
    }

    @EventHandler
    private void onScroll(MouseScrollEvent event) {
        if (!scroll.isEnabled() || Minecraft.getInstance().gui.screen() != null || event.vertical == 0) return;
        scrollLevel = (float) Math.clamp(scrollLevel * Math.pow(1.25, Math.signum(event.vertical)), 1.2, 50);
        event.setCancelled(true);
    }
}
