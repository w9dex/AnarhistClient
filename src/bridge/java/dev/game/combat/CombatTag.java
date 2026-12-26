package dev.game.combat;

import dev.core.event.bus.EventHandler;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.mixin.gui.BossHealthOverlayAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CombatTag {
    private static final CombatTag INSTANCE = new CombatTag();

    private static final String[] ENTER = {
        "pvp", "пвп", "в бою", "режим боя", "режиме боя", "боевой режим", "combat", "не выходите", "не выходи", "do not log", "don't log", "combatlog"
    };
    private static final String[] EXIT = {
        "вышли из режима", "вышел из режима", "больше не в бою", "вы больше не", "режим pvp окончен", "режим пвп окончен", "режим pvp закончен",
        "pvp закончился", "пвп закончился", "можете выходить", "можно выходить", "no longer in combat", "out of combat", "left combat", "combat ended",
        "you may log", "you can log"
    };
    private static final Pattern SECONDS = Pattern.compile("(\\d{1,3})(?:[.,]\\d)?\\s*(?:с\\b|сек|s\\b|sec|секунд)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NUMBER = Pattern.compile("(\\d{1,3})");

    private volatile long serverUntil;
    private volatile long ownUntil;
    private volatile String bossText = "";
    private volatile String lastSource = "";
    private volatile int fallbackSeconds = 30;
    private volatile List<String> extra = List.of();

    private CombatTag() {
    }

    public static CombatTag get() {
        return INSTANCE;
    }

    public void setFallbackSeconds(int seconds) {
        fallbackSeconds = Math.max(5, seconds);
    }

    public void setExtraWords(String commaSeparated) {
        List<String> words = new ArrayList<>();
        for (String w : commaSeparated.split(",")) {
            String t = w.strip().toLowerCase(Locale.ROOT);
            if (!t.isEmpty()) words.add(t);
        }
        extra = List.copyOf(words);
    }

    public boolean tagged() {
        return !bossText.isEmpty() || System.currentTimeMillis() < Math.max(serverUntil, ownUntil);
    }

    public float secondsLeft() {
        long until = Math.max(serverUntil, ownUntil);
        long now = System.currentTimeMillis();
        float left = Math.max(0, (until - now) / 1000f);
        if (!bossText.isEmpty()) {
            Integer parsed = seconds(bossText);
            return parsed != null ? parsed : left > 0 ? left : -1;
        }
        return left;
    }

    public String source() {
        return lastSource;
    }

    public void clear() {
        serverUntil = 0;
        ownUntil = 0;
        bossText = "";
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        clear();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            bossText = "";
            return;
        }
        String found = "";
        try {
            for (LerpingBossEvent boss : ((BossHealthOverlayAccessor) mc.gui.hud.getBossOverlay()).ruhtles$events().values()) {
                String text = plain(boss.getName());
                if (enters(text) && !exits(text)) {
                    found = text;
                    break;
                }
            }
        } catch (RuntimeException ignored) {
        }
        if (!found.isEmpty()) lastSource = "boss bar";
        bossText = found;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundSetActionBarTextPacket bar) {
            read(bar.text(), true);
        } else if (event.packet instanceof ClientboundSystemChatPacket chat) {
            read(chat.content(), chat.overlay());
        } else if (event.packet instanceof ClientboundDamageEventPacket damage) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer self = mc.player;
            if (self == null || mc.level == null || damage.entityId() != self.getId()) return;
            Entity cause = mc.level.getEntity(damage.sourceCauseId());
            if (cause instanceof Player && cause != self) own("hit by " + ((Player) cause).getGameProfile().name());
        }
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (event.entity instanceof Player && event.entity != Minecraft.getInstance().player) own("you hit a player");
    }

    private void own(String why) {
        ownUntil = System.currentTimeMillis() + fallbackSeconds * 1000L;
        lastSource = why;
    }

    private void read(Component component, boolean actionBar) {
        String text = plain(component);
        if (text.isEmpty()) return;
        if (exits(text)) {
            serverUntil = 0;
            ownUntil = 0;
            lastSource = "server: over";
            return;
        }
        if (!enters(text)) return;
        Integer seconds = seconds(text);
        long now = System.currentTimeMillis();
        long length = seconds != null ? seconds * 1000L + 1200 : actionBar ? 2500 : fallbackSeconds * 1000L;
        serverUntil = Math.max(actionBar ? now : serverUntil, now + length);
        lastSource = actionBar ? "action bar" : "chat";
    }

    private boolean enters(String text) {
        for (String word : ENTER) if (text.contains(word)) return true;
        for (String word : extra) if (text.contains(word)) return true;
        return false;
    }

    private static boolean exits(String text) {
        for (String word : EXIT) if (text.contains(word)) return true;
        return false;
    }

    private static Integer seconds(String text) {
        Matcher m = SECONDS.matcher(text);
        if (m.find()) return Integer.parseInt(m.group(1));
        Matcher n = NUMBER.matcher(text);
        if (n.find()) {
            int value = Integer.parseInt(n.group(1));
            if (value > 0 && value <= 300) return value;
        }
        return null;
    }

    private static String plain(Component component) {
        if (component == null) return "";
        return component.getString().replaceAll("§.", "").toLowerCase(Locale.ROOT);
    }
}
