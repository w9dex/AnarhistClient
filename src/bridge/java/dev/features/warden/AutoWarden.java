package dev.features.warden;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderHudEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import java.util.WeakHashMap;

public final class AutoWarden extends Module {
    final ModeSetting mode = add(new ModeSetting("Chest selection", "auto", "auto", "custom"));
    final TextSetting items = add(new TextSetting("Loot items", "Comma-separated item IDs. Empty takes everything", ""));
    final WardenMarks marks = add(new WardenMarks().visibleWhen(() -> false));
    private final BooleanSetting hud = add(new BooleanSetting("HUD", true));
    private final WeakHashMap<LocalPlayer, WardenRun> sessions = new WeakHashMap<>();

    public AutoWarden() {
        super("AutoWarden", "Visits chests, collects selected items and delivers loot to a marked container", Category.MISC);
    }

    @EventHandler
    private void tick(TickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (!mc.player.isAlive()) {
            var run = sessions.remove(mc.player);
            if (run != null) run.stop(mc);
            return;
        }
        sessions.computeIfAbsent(mc.player, ignored -> new WardenRun()).tick(mc, this);
    }

    @EventHandler
    private void draw(RenderHudEvent event) {
        var run = sessions.get(Minecraft.getInstance().player);
        if (hud.isEnabled() && run != null) WardenHud.draw(event, run);
    }

    protected void onDisable() {
        sessions.values().forEach(run -> run.stop(Minecraft.getInstance()));
        sessions.clear();
    }
}
