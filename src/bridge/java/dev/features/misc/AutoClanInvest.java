package dev.features.misc;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.TextSetting;
import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AutoClanInvest extends Module {
    private static final long INVESTMENT_INTERVAL_MILLIS = 1000L;
    private static final Pattern COINS = Pattern.compile("Монет:\\s*([\\d, ]+)");

    private final TextSetting balanceThreshold = add(new TextSetting("Balance", "Invest once your coins reach this amount", "1000000", 12, "1000000"));
    private final TextSetting investmentAmount = add(new TextSetting("Amount", "Coins sent with /clan invest", "500000", 12, "500000"));

    public static int balance;
    private long lastInvest;
    private volatile String stopReason;

    public AutoClanInvest() {
        super("AutoClanInvest", "Invests coins into your clan once the balance passes a threshold", Category.MISC);
    }

    @Override
    protected void onEnable() {
        balance = 0;
        lastInvest = 0;
        stopReason = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null && !anarchyScoreboard(mc.level.getScoreboard())) {
            ChatUtil.warn("Включи ScoreBoard");
            ChatUtil.info("/sbtoggle");
            setEnabled(false);
        }
    }

    private static boolean anarchyScoreboard(Scoreboard scoreboard) {
        for (Objective objective : scoreboard.getObjectives()) {
            if (objective.getDisplayName().getString().contains("Анархия-")) return true;
        }
        return false;
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSystemChatPacket packet)) return;
        String message = packet.content().getString();
        if (message.contains("[⚔] Помощь по Кланам:")) stopReason = "Создай клан";
        if (message.contains("Максимальный баланс клана")) stopReason = "Прокачай клан";
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        String reason = stopReason;
        if (reason != null) {
            stopReason = null;
            setEnabled(false);
            ChatUtil.warn(reason);
            return;
        }
        Scoreboard scoreboard = mc.level.getScoreboard();
        if (!anarchyScoreboard(scoreboard)) {
            ChatUtil.warn("Включи ScoreBoard");
            ChatUtil.info("/sbtoggle");
            setEnabled(false);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastInvest < INVESTMENT_INTERVAL_MILLIS) return;
        lastInvest = now;
        Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return;
        List<PlayerScoreEntry> scores = new ArrayList<>(scoreboard.listPlayerScores(sidebar));
        scores.removeIf(score -> score.owner() == null || score.owner().startsWith("#"));
        scores.sort((a, b) -> Integer.compare(b.value(), a.value()));
        for (PlayerScoreEntry score : scores) {
            String owner = score.owner();
            PlayerTeam team = scoreboard.getPlayersTeam(owner);
            String formatted = PlayerTeam.formatNameForTeam(team, Component.literal(owner)).getString();
            String plain = formatted.replaceAll("§.", "");
            if (!formatted.contains("Монет: ")) continue;
            Matcher matcher = COINS.matcher(plain);
            if (!matcher.find()) continue;
            try {
                balance = Integer.parseInt(matcher.group().replaceAll("\\D+", ""));
                int threshold = Integer.parseInt(balanceThreshold.get().replaceAll("\\D+", ""));
                if (balance >= threshold) {
                    int amount = Integer.parseInt(investmentAmount.get().replaceAll("\\D+", ""));
                    mc.getConnection().sendCommand("clan invest " + amount);
                }
            } catch (NumberFormatException ignored) {
            }
        }
    }
}
