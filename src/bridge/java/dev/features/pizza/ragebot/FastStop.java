package dev.features.pizza.ragebot;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.features.pizza.legitbot.AbstractStop;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public class FastStop extends AbstractStop {
    public FastStop() {
        super("FastStop", "No slide when you let go of the movement keys", Category.RAGEBOT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) return;
        var o = mc.options;
        boolean moving = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown();
        if (!moving) brake(player);
    }
}
