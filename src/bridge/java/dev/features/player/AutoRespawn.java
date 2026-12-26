package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;

public class AutoRespawn extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", "Seconds on the death screen before respawning", 1.2, 1, 5, 0.1));

    private long diedAt;

    public AutoRespawn() {
        super("AutoRespawn", "Respawns after you die", Category.MISC);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.gui.screen() instanceof DeathScreen)) {
            diedAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (diedAt == 0) diedAt = now;
        if (now - diedAt < delay.get() * 1000) return;
        mc.player.respawn();
        mc.gui.setScreen(null);
        diedAt = 0;
    }
}
