package dev.ui.hud;

import asura.client.modules.impl.display.NotificationsModule;
import dev.gfx.canvas.Icon;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/** Sends messages of the source features to Asura's notification cards. */
public final class Notifications {
    public enum Kind { ON, OFF, INFO, ERROR }

    private static volatile boolean enabled;

    private Notifications() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void push(String title, String message, Kind kind, @Nullable Icon icon) {
        // module toggles are already reported by Asura itself
        if (!enabled || kind == Kind.ON || kind == Kind.OFF) return;
        Minecraft.getInstance().execute(() -> NotificationsModule.message(title, message, kind == Kind.ERROR));
    }
}
