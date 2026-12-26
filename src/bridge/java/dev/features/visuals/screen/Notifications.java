package dev.features.visuals.screen;

import dev.features.visuals.world.Sounds;
import dev.core.module.Category;
import dev.core.module.Module;

public class Notifications extends Module {
    public Notifications() {
        super("Notifications", "Cards with messages of the client features", Category.RENDER);
    }

    @Override
    public boolean enabledByDefault() {
        return true;
    }

    @Override
    protected void onEnable() {
        dev.ui.hud.Notifications.setEnabled(true);
    }

    @Override
    protected void onDisable() {
        dev.ui.hud.Notifications.setEnabled(false);
    }

    public static void show(String title, String message, boolean error) {
        if (!dev.ui.hud.Notifications.enabled()) return;
        dev.ui.hud.Notifications.push(title, message, error ? dev.ui.hud.Notifications.Kind.ERROR : dev.ui.hud.Notifications.Kind.INFO, null);
        Sounds.notification(error);
    }
}
