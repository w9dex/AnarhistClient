package dev.features.bots;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The per-session values the bots card shows, ported from Britva: anarchy number from the scoreboard title
 * (Bots.readSessionAnarchy), hub detection (BossHealthOverlay.updateHubStatus), limbo (black wool / concrete under
 * the feet) and the "Монет:" sidebar balance (AutoBuy.readBalance).
 */
public final class BotStats {
    private static final String ANARCHY_PREFIX = "Анархия-";
    private static final Pattern BALANCE_NUMBER = Pattern.compile("[\\d,]+");
    private static final String HUB_NPC = "s_funtime_3";

    private BotStats() {
    }

    public static @Nullable String anarchy(@Nullable ClientLevel level) {
        if (level == null) return null;
        try {
            for (Objective objective : level.getScoreboard().getObjectives()) {
                String title = objective.getDisplayName().getString();
                int start = title.indexOf(ANARCHY_PREFIX);
                if (start < 0) continue;
                StringBuilder digits = new StringBuilder();
                for (int i = start + ANARCHY_PREFIX.length(); i < title.length(); i++) {
                    char c = title.charAt(i);
                    if (c < '0' || c > '9') break;
                    digits.append(c);
                }
                if (!digits.isEmpty()) return digits.toString();
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    public static boolean hub(@Nullable ClientLevel level, @Nullable LocalPlayer player) {
        if (level == null || player == null || level.dimension() == Level.NETHER || anarchy(level) != null) return false;
        for (Entity entity : level.entitiesForRendering()) {
            if (entity != player && HUB_NPC.equals(entity.getName().getString())) return true;
        }
        return false;
    }

    public static boolean limbo(@Nullable ClientLevel level, @Nullable LocalPlayer player) {
        if (level == null || player == null) return false;
        BlockPos below = player.blockPosition().below();
        Block block = level.getBlockState(below).getBlock();
        return block == Blocks.WOOL.black() || block == Blocks.CONCRETE.black();
    }

    /** Britva formatSessionAnarchy. */
    public static String anarchyText(BotSession session) {
        LocalPlayer player = session.player();
        ClientLevel level = session.level();
        if (player == null) return dev.ui.kit.Lang.tr("not in game");
        if (hub(level, player)) return dev.ui.kit.Lang.tr("hub");
        String anarchy = anarchy(level);
        if (anarchy != null) return anarchy;
        if (level != null && level.dimension() == Level.NETHER) return dev.ui.kit.Lang.tr("nether");
        return dev.ui.kit.Lang.tr(limbo(level, player) ? "limbo" : "unknown");
    }

    /** AutoBuy.readBalance: the "Монет: N" line of the sidebar, -1 when there is none. */
    public static int balance(@Nullable ClientLevel level) {
        if (level == null) return -1;
        try {
            Scoreboard scoreboard = level.getScoreboard();
            Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
            if (objective == null) return -1;
            List<PlayerScoreEntry> scores = new ArrayList<>(scoreboard.listPlayerScores(objective));
            for (int i = scores.size() - 1; i >= 0; i--) {
                PlayerScoreEntry score = scores.get(i);
                if (score.owner().startsWith("#")) continue;
                PlayerTeam team = scoreboard.getPlayersTeam(score.owner());
                if (team == null) continue;
                String text = PlayerTeam.formatNameForTeam(team, Component.literal(score.owner())).getString();
                if (!text.contains("Монет: ")) continue;
                Matcher matcher = BALANCE_NUMBER.matcher(text.substring(text.indexOf("Монет: ")));
                if (matcher.find()) {
                    try {
                        return Integer.parseInt(matcher.group().replace(",", ""));
                    } catch (NumberFormatException e) {
                        return -1;
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        return -1;
    }

    /** Britva formatSessionBalance. */
    public static String balanceText(BotSession session) {
        int balance = balance(session.level());
        if (balance < 0) return dev.ui.kit.Lang.tr("unknown");
        if (balance >= 1_000_000) return String.format(Locale.ROOT, "%.1fM", balance / 1_000_000.0);
        return balance >= 1000 ? String.format(Locale.ROOT, "%.1fk", balance / 1000.0) : String.valueOf(balance);
    }
}
