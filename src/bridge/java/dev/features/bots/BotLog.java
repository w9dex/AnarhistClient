package dev.features.bots;

import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Messages of the bot system for the user (Britva ClientChat + BotDebugLog). A message written while a background
 * session is swapped in would land in that bot's chat, so everything is queued and flushed from the foreground.
 */
public final class BotLog {
    private static final int HISTORY = 60;
    private static final ArrayDeque<String> pending = new ArrayDeque<>();
    private static final ArrayDeque<String> history = new ArrayDeque<>();

    private BotLog() {
    }

    /** Shown in the foreground chat and in the bots screen. */
    public static void say(String message) {
        synchronized (pending) {
            pending.add(message);
        }
        remember(message);
    }

    /** Only for the bots card status line: kept in the history, never sent to the chat. */
    public static void note(String message) {
        remember(message);
    }

    /** Only written to the trace log and the bots screen log, not to chat. */
    public static void debug(String nickname, String message) {
        dev.lib.Trace.log("bots", nickname + ": " + message);
    }

    private static void remember(String message) {
        synchronized (history) {
            history.addLast(message);
            while (history.size() > HISTORY) history.removeFirst();
        }
    }

    public static List<String> recent(int count) {
        synchronized (history) {
            List<String> all = new ArrayList<>(history);
            return all.subList(Math.max(0, all.size() - count), all.size());
        }
    }

    public static String last() {
        synchronized (history) {
            return history.isEmpty() ? "" : history.peekLast();
        }
    }

    static void flush() {
        if (BotContext.swapped()) return;
        Minecraft mc = Minecraft.getInstance();
        List<String> out;
        synchronized (pending) {
            if (pending.isEmpty()) return;
            out = new ArrayList<>(pending);
            pending.clear();
        }
        if (mc.player == null) return;
        for (String message : out) ChatUtil.send(ChatUtil.prefix("bot").append(net.minecraft.network.chat.Component.literal(message)));
    }
}
