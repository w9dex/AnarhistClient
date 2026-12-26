package dev.features.misc;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameJoinedEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.TextSetting;
import dev.game.ChatUtil;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/** Sends the command that takes you from the hub into a game mode, and again when you land back in the hub. */
public class AutoJoin extends Module {
    private static final long BETWEEN_COMMANDS_MS = 700;

    private final TextSetting command = add(new TextSetting("Command", "Command to send in the lobby, several split by ;", "", 128, "/an214"));
    private final TextSetting server = add(new TextSetting("Server", "Only on servers whose address has this text, empty for any", "", 64, "reallyworld"));
    private final ModeSetting detect = add(new ModeSetting("Detect", "Scoreboard: sends while the scoreboard looks like the lobby and again when you come back. Join Only: once after joining the server",
        "Scoreboard", List.of("Scoreboard", "Join Only")));
    private final TextSetting lobbyWords = add(new TextSetting("Lobby Words", "Words in the scoreboard that mean you are in the lobby, split by commas", "лобби,хаб,lobby,hub", 128, "лобби,хаб")
        .visibleWhen(() -> detect.is("Scoreboard")));
    private final TextSetting gameWords = add(new TextSetting("Game Words", "Words in the scoreboard that mean you are already in a game, split by commas", "анархия,anarchy,гриф", 128, "анархия")
        .visibleWhen(() -> detect.is("Scoreboard")));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Seconds after joining or changing worlds before the command is sent", 3, 0.5, 30, 0.5));
    private final NumberSetting retry = add(new NumberSetting("Retry", "Seconds between tries while you are still in the lobby", 10, 2, 120, 1));
    private final NumberSetting maxTries = add(new NumberSetting("Max Tries", "Tries in a row before it gives up, 0 for no limit", 6, 0, 50, 1));
    private final BooleanSetting notify = add(new BooleanSetting("Notify", "Write to chat when the command is sent", true));

    private final Deque<String> queue = new ArrayDeque<>();
    private long worldAt;
    private long nextTry;
    private long nextCommand;
    private int tries;
    private boolean joinPending;
    private long sentAt;

    public AutoJoin() {
        super("AutoJoin", "Sends a command to enter a game mode after you join the lobby", Category.MISC);
    }

    @Override
    protected void onEnable() {
        reset();
        joinPending = true;
        worldAt = System.currentTimeMillis();
        if (command.isEmpty()) ChatUtil.warn("AutoJoin: " + Lang.tr("Set the command first"));
    }

    @Override
    protected void onDisable() {
        queue.clear();
    }

    private void reset() {
        queue.clear();
        tries = 0;
        nextTry = 0;
        sentAt = 0;
    }

    @EventHandler
    private void onJoined(GameJoinedEvent event) {
        reset();
        joinPending = true;
        worldAt = System.currentTimeMillis();
    }

    @EventHandler
    private void onWorld(WorldChangeEvent event) {
        long now = System.currentTimeMillis();
        // a new world after our command means the server moved us; in Join Only mode that is the end of it
        if (sentAt != 0 && now - sentAt > 300) joinPending = false;
        queue.clear();
        tries = 0;
        nextTry = 0;
        worldAt = now;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        reset();
        joinPending = false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (mc.player == null || mc.level == null || connection == null) return;
        long now = System.currentTimeMillis();
        if (!queue.isEmpty()) {
            if (now >= nextCommand) send(connection, queue.poll(), now);
            return;
        }
        if (command.isEmpty() || !serverMatches(mc) || now - worldAt < delay.get() * 1000 || now < nextTry) return;
        if (maxTries.getInt() > 0 && tries >= maxTries.getInt()) return;
        boolean go = detect.is("Scoreboard") ? inLobby(mc) : joinPending;
        if (!go) return;

        tries++;
        nextTry = now + (long) (retry.get() * 1000);
        for (String part : command.get().split(";")) {
            String text = part.strip();
            if (!text.isEmpty()) queue.add(text);
        }
        if (notify.isEnabled() && !queue.isEmpty()) {
            ChatUtil.info("AutoJoin: " + Lang.format("sending %s (try %d)", command.get().strip(), tries));
        }
        nextCommand = now;
    }

    /** Sends one command the way a player types it: with a slash as a command, without as a chat line. */
    private void send(ClientPacketListener connection, String text, long now) {
        if (text.startsWith("/")) {
            String bare = text.substring(1).strip();
            if (!bare.isEmpty()) connection.sendCommand(bare);
        } else {
            connection.sendChat(text);
        }
        sentAt = now;
        nextCommand = now + BETWEEN_COMMANDS_MS;
    }

    private boolean serverMatches(Minecraft mc) {
        ServerData data = mc.getCurrentServer();
        if (data == null) return false;
        String want = server.get().strip().toLowerCase(Locale.ROOT);
        return want.isEmpty() || data.ip.toLowerCase(Locale.ROOT).contains(want);
    }

    /** Lobby words in the sidebar title or lines, and no game words there. */
    private boolean inLobby(Minecraft mc) {
        String board = sidebarText(mc.level.getScoreboard());
        if (board.isEmpty()) return false;
        if (containsAny(board, gameWords.get())) return false;
        return containsAny(board, lobbyWords.get());
    }

    private static boolean containsAny(String text, String words) {
        for (String word : words.split(",")) {
            String w = word.strip().toLowerCase(Locale.ROOT).replace('ё', 'е');
            if (!w.isEmpty() && text.contains(w)) return true;
        }
        return false;
    }

    private static String sidebarText(Scoreboard scoreboard) {
        Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) return "";
        StringBuilder out = new StringBuilder(sidebar.getDisplayName().getString()).append('\n');
        List<PlayerScoreEntry> scores = new ArrayList<>(scoreboard.listPlayerScores(sidebar));
        for (PlayerScoreEntry score : scores) {
            if (score.isHidden()) continue;
            Component line = score.display() != null ? score.display()
                : PlayerTeam.formatNameForTeam(scoreboard.getPlayersTeam(score.owner()), score.ownerName());
            out.append(line.getString()).append('\n');
        }
        return out.toString().replaceAll("§.", "").toLowerCase(Locale.ROOT).replace('ё', 'е');
    }
}
