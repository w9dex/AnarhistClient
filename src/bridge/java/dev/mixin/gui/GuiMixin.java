package dev.mixin.gui;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.boot.Ruhtles;
import dev.core.event.game.OpenScreenEvent;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @WrapMethod(method = "setScreen")
    private void onSetScreen(@Nullable Screen screen, Operation<Void> original) {
        OpenScreenEvent event = Ruhtles.EVENT_BUS.post(OpenScreenEvent.get(screen));
        if (!event.isCancelled()) original.call(event.screen);
    }
}
