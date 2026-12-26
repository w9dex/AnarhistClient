package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public class AutoSprint extends Module {
    public AutoSprint() {
        super("AutoSprint", "Holds the sprint key for you", Category.MOVEMENT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        KeyMapping sprint = mc.options.keySprint;
        if (!sprint.isDown()) sprint.setDown(true);
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        KeyMapping sprint = mc.options.keySprint;
        if (!sprint.isDown()) return;

        sprint.setDown(mc.options.toggleSprint().get());
    }
}
