package dev.features.player;

import dev.boot.Ruhtles;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.ui.kit.Lang;
import dev.ui.hud.Notifications;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.features.misc.StaffAlert;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.TextSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ChatUtil;
import dev.game.entity.Friends;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AutoLeave extends Module {
    private final ModeSetting action = add(new ModeSetting("Action", "What to do when it is time to leave", "Disconnect",
        List.of("Disconnect", "/spawn", "/hub", "Custom")));
    private final TextSetting command = add(new TextSetting("Command", "The command to send, with or without the slash", "/spawn")
        .visibleWhen(() -> action.is("Custom")));
    private final BooleanSetting lowHealth = add(new BooleanSetting("Low Health", "Leave when your health is low", true));
    private final NumberSetting health = add(new NumberSetting("Health", "Leave below this many hearts", 4, 0.5, 10, 0.5)
        .visibleWhen(lowHealth::isEnabled));
    private final BooleanSetting players = add(new BooleanSetting("Players", "Leave when a player who is not a friend comes close", false));
    private final NumberSetting range = add(new NumberSetting("Range", "How close a player may come, in blocks", 16, 2, 128, 1)
        .visibleWhen(players::isEnabled));
    private final BooleanSetting staff = add(new BooleanSetting("Staff", "Leave when staff join, by the markers of Staff Alert", true));
    private final BooleanSetting staffOnline = add(new BooleanSetting("Staff Already Online", "Also leave for staff that were online when you came", false)
        .visibleWhen(staff::isEnabled));

    private final Set<String> knownStaff = new HashSet<>();
    private boolean firstLook = true;
    private int ticks;

    public AutoLeave() {
        super("AutoLeave", "Leaves the server when it gets dangerous", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        knownStaff.clear();
        firstLook = true;
        ticks = 0;
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        knownStaff.clear();
        firstLook = true;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        knownStaff.clear();
        firstLook = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.getConnection() == null) return;
        ticks++;
        String reason = reason(mc, player);
        if (reason == null) return;
        if (action.is("Disconnect") && dev.game.combat.CombatTag.get().tagged()) {
            long now = System.currentTimeMillis();
            if (now - lastTagNotice > 5000) {
                lastTagNotice = now;
                Notifications.push("AutoLeave", Lang.format("%s, but PvP mode is on: leaving now would kill you, waiting", reason), Notifications.Kind.ERROR, null);
            }
            return;
        }
        leave(mc, reason);
    }

    private long lastTagNotice;

    private @Nullable String reason(Minecraft mc, LocalPlayer player) {
        if (lowHealth.isEnabled() && player.isAlive() && player.getHealth() > 0 && player.getHealth() <= health.get() * 2) {
            return Lang.format("Health %.1f", player.getHealth() / 2);
        }
        if (players.isEnabled()) {
            double limit = range.get() * range.get();
            for (Player other : mc.level.players()) {
                if (other == player || !other.isAlive() || other.isSpectator()) continue;
                String name = other.getGameProfile().name();
                if (Friends.isFriend(name) || dev.features.combat.AntiBot.isBot(other)) continue;
                if (mc.getConnection().getPlayerInfo(other.getUUID()) == null) continue;
                if (other.distanceToSqr(player) <= limit) return Lang.format("%s is %.0f blocks away", name, other.distanceTo(player));
            }
        }
        if (staff.isEnabled() && ticks % 20 == 0 && Ruhtles.MODULES != null) {
            Set<String> online = Ruhtles.MODULES.get(StaffAlert.class).onlineStaff();
            if (firstLook) {
                firstLook = false;
                if (staffOnline.isEnabled() && !online.isEmpty()) return Lang.format("Staff online: %s", String.join(", ", online));
                knownStaff.addAll(online);
                return null;
            }
            for (String name : online) {
                if (knownStaff.add(name)) return Lang.format("Staff joined: %s", name);
            }
        }
        return null;
    }

    private void leave(Minecraft mc, String reason) {
        setEnabled(false);
        Notifications.push("AutoLeave", reason, Notifications.Kind.ERROR, null);
        switch (action.get()) {
            case "/spawn" -> sendCommand(mc, "spawn", reason);
            case "/hub" -> sendCommand(mc, "hub", reason);
            case "Custom" -> sendCommand(mc, command.get(), reason);
            default -> mc.disconnectFromWorld(Component.literal("AutoLeave: " + reason));
        }
    }

    private static void sendCommand(Minecraft mc, String text, String reason) {
        String line = text.strip();
        if (line.startsWith("/")) line = line.substring(1).strip();
        if (line.isEmpty() || mc.getConnection() == null) {
            mc.disconnectFromWorld(Component.literal("AutoLeave: " + reason));
            return;
        }
        ChatUtil.warn(Lang.format("AutoLeave: %s, sending /%s", reason, line));
        mc.getConnection().sendCommand(line);
    }
}
