package dev.features.misc;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.ui.kit.Lang;
import dev.ui.hud.Notifications;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ClientSounds;
import dev.game.ChatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.PlayerTeam;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class StaffAlert extends Module {
    private static final List<String> MARKERS = List.of("Admin", "Mod", "Helper", "Owner", "Staff", "Модер", "Админ", "Хелпер");

    private final MultiModeSetting markers = add(new MultiModeSetting("Markers", "Words in a tab list name that mark staff", MARKERS, MARKERS));
    private final BooleanSetting leaves = add(new BooleanSetting("Leaves", "Also tell when staff leave", true));
    private final BooleanSetting sound = add(new BooleanSetting("Sound", "Play a sound when staff join", true));

    private final Map<String, String> staff = new HashMap<>();
    private int ticks;
    private boolean first;

    public StaffAlert() {
        super("Staff Alert", "Warns when staff are in the tab list", Category.MISC);
    }

    @Override
    protected void onEnable() {
        staff.clear();
        first = true;
        ticks = 0;
        check();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        staff.clear();
        first = true;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        staff.clear();
        first = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++ticks % 20 == 0) check();
    }

    private void check() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return;

        Map<String, String> now = new LinkedHashMap<>();
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            String name = info.getProfile().name();
            String shown = tabName(info);
            if (isStaff(shown, name)) now.put(name, shown);
        }

        if (first) {
            first = false;
            if (!now.isEmpty()) {
                ChatUtil.warn(Lang.format("Staff online (%d): %s", now.size(), String.join(", ", now.values())));
                alert(Lang.format("Staff online: %d", now.size()), String.join(", ", now.keySet()));
            }
        } else {
            for (Map.Entry<String, String> entry : now.entrySet()) {
                if (staff.containsKey(entry.getKey())) continue;
                ChatUtil.send(ChatUtil.prefix().append(Component.literal(Lang.format("Staff joined: %s", entry.getValue())).withStyle(ChatFormatting.RED)));
                alert(Lang.tr("Staff joined"), entry.getValue());
            }
            if (leaves.isEnabled()) {
                for (Map.Entry<String, String> entry : staff.entrySet()) {
                    if (now.containsKey(entry.getKey())) continue;
                    ChatUtil.info(Lang.format("Staff left: %s", entry.getValue()));
                    Notifications.push(Lang.tr("Staff left"), entry.getValue(), Notifications.Kind.INFO, null);
                }
            }
        }
        staff.clear();
        staff.putAll(now);
    }

    private void alert(String title, String message) {
        Notifications.push(title, message, Notifications.Kind.ERROR, null);
        if (sound.isEnabled()) ClientSounds.play(ClientSounds.Sound.WARNING);
    }

    private static String tabName(PlayerInfo info) {
        Component name = info.getTabListDisplayName() != null ? info.getTabListDisplayName()
            : PlayerTeam.formatNameForTeam(info.getTeam(), Component.literal(info.getProfile().name()));
        String text = ChatFormatting.stripFormatting(name.getString());
        return text == null ? info.getProfile().name() : text.strip();
    }

    public java.util.Set<String> onlineStaff() {
        Minecraft mc = Minecraft.getInstance();
        java.util.Set<String> names = new java.util.HashSet<>();
        if (mc.getConnection() == null) return names;
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            String name = info.getProfile().name();
            if (isStaff(tabName(info), name)) names.add(name);
        }
        return names;
    }

    public Map<String, String> onlineStaffRanks() {
        Minecraft mc = Minecraft.getInstance();
        Map<String, String> ranks = new LinkedHashMap<>();
        if (mc.getConnection() == null) return ranks;
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            String name = info.getProfile().name();
            String shown = tabName(info);
            if (isStaff(shown, name)) ranks.put(name, rankOf(shown, name));
        }
        return ranks;
    }

    private static String rankOf(String shown, String name) {
        return shown.replace(name, " ").replaceAll("[\\[\\]|]", " ").replaceAll("\\s+", " ").strip();
    }

    private boolean isStaff(String shown, String name) {
        String lower = shown.toLowerCase(Locale.ROOT).replace(name.toLowerCase(Locale.ROOT), " ");
        for (String marker : markers.get()) {
            if (lower.contains(marker.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }
}
