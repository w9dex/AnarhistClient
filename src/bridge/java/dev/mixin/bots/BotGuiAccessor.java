package dev.mixin.bots;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Raw access to the current screen, so a session swap moves the screen without its open/close lifecycle. */
@Mixin(Gui.class)
public interface BotGuiAccessor {
    @Accessor("screen")
    Screen ruhtles$botScreen();

    @Accessor("screen")
    void ruhtles$setBotScreen(Screen screen);
}
