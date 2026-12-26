package dev.core.event.game;

import dev.core.event.Cancellable;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

public class OpenScreenEvent extends Cancellable {
    private static final OpenScreenEvent INSTANCE = new OpenScreenEvent();

    public @Nullable Screen screen;

    public static OpenScreenEvent get(@Nullable Screen screen) {
        INSTANCE.setCancelled(false);
        INSTANCE.screen = screen;
        return INSTANCE;
    }
}
