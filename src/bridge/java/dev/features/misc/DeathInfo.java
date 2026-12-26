package dev.features.misc;

import dev.core.event.game.OpenScreenEvent;
import dev.core.event.game.TickEvent;
import dev.ui.kit.Lang;
import dev.ui.hud.Notifications;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.features.map.Gps;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class DeathInfo extends Module {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final BooleanSetting waypoint = add(new BooleanSetting("Waypoint", "Put a GPS mark on the place of death", true));

    private boolean dead;

    public DeathInfo() {
        super("Death Info", "Tells the coordinates of your death", Category.MISC);
    }

    @Override
    protected void onEnable() {
        LocalPlayer player = Minecraft.getInstance().player;
        dead = player != null && player.isDeadOrDying();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (player.isDeadOrDying()) died();
        else if (player.isAlive()) dead = false;
    }

    @EventHandler
    private void onScreen(OpenScreenEvent event) {
        if (event.screen instanceof DeathScreen) died();
    }

    private void died() {
        if (dead) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        dead = true;

        int x = player.getBlockX(), y = player.getBlockY(), z = player.getBlockZ();
        String dimension = dimensionName(mc.level);
        String time = LocalTime.now().format(TIME);
        dev.features.map.Waypoints.death(x, y, z, mc.level.dimension().identifier().toString());
        ChatUtil.warn(Lang.format("You died at %d %d %d in the %s at %s", x, y, z, dimension, time));
        Notifications.push(Lang.tr("Death"), Lang.format("%d %d %d, %s", x, y, z, dimension), Notifications.Kind.INFO, null);
        if (waypoint.isEnabled() && Gps.get() != null) Gps.get().set(x + 0.5, (double) y, z + 0.5, Lang.tr("Death"));
    }

    private static String dimensionName(Level level) {
        if (level.dimension() == Level.OVERWORLD) return Lang.tr("Overworld");
        if (level.dimension() == Level.NETHER) return Lang.tr("Nether");
        if (level.dimension() == Level.END) return Lang.tr("End");
        return level.dimension().identifier().toString();
    }
}
