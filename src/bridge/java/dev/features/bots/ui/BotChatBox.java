package dev.features.bots.ui;

import dev.features.bots.BotContext;
import dev.features.bots.BotSession;
import dev.gfx.canvas.font.Font;
import dev.mixin.bots.BotChatAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Wrapped, coloured lines of a bot's own chat for the chat box on the bot card. */
final class BotChatBox {
    static final int WHITE = 0xFFFFFFFF;
    private static final int MAX_MESSAGES = 80;

    record Segment(String text, int color) {
    }

    private record Cached(float width, List<List<Segment>> lines) {
    }

    private final Map<GuiMessage, Cached> cache = new IdentityHashMap<>();

    /** The chat of a session: the visible one while it is played, its own one in the background. */
    static @Nullable ChatComponent chatOf(BotSession session) {
        return session.isControlled() ? BotContext.visibleChat() : session.chat();
    }

    /** Oldest-first wrapped lines of the newest messages. */
    List<List<Segment>> lines(@Nullable ChatComponent chat, Font font, float size, float width) {
        List<List<Segment>> out = new ArrayList<>();
        if (chat == null) return out;
        List<GuiMessage> messages = new ArrayList<>(((BotChatAccessor) chat).ruhtles$messages());
        int count = Math.min(messages.size(), MAX_MESSAGES);
        if (cache.size() > 400) cache.clear();
        for (int i = count - 1; i >= 0; i--) {
            GuiMessage message = messages.get(i);
            Cached cached = cache.get(message);
            if (cached == null || cached.width != width) {
                cached = new Cached(width, wrap(segments(message.content()), font, size, width));
                cache.put(message, cached);
            }
            out.addAll(cached.lines);
        }
        return out;
    }

    private static List<List<Segment>> wrap(List<Segment> segments, Font font, float size, float width) {
        List<List<Segment>> lines = new ArrayList<>();
        List<Segment> line = new ArrayList<>();
        float used = 0;
        for (Segment segment : segments) {
            String text = segment.text;
            while (!text.isEmpty()) {
                int newline = text.indexOf('\n');
                String part = newline >= 0 ? text.substring(0, newline) : text;
                int fit = fit(part, font, size, width - used);
                if (fit == 0 && used == 0) fit = Math.min(1, part.length());
                if (fit < part.length() && fit > 0) {
                    int space = part.lastIndexOf(' ', fit);
                    if (space > 0) fit = space + 1;
                    else if (used > 0) fit = 0;
                }
                String piece = part.substring(0, fit);
                if (!piece.isEmpty()) {
                    line.add(new Segment(piece, segment.color));
                    used += font.width(piece, size);
                }
                boolean broke = fit < part.length() || newline >= 0;
                text = fit < part.length() ? text.substring(fit) : newline >= 0 ? text.substring(newline + 1) : "";
                if (broke) {
                    lines.add(line);
                    line = new ArrayList<>();
                    used = 0;
                }
            }
        }
        if (!line.isEmpty() || lines.isEmpty()) lines.add(line);
        return lines;
    }

    private static int fit(String text, Font font, float size, float width) {
        if (font.width(text, size) <= width) return text.length();
        int lo = 0;
        int hi = text.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (font.width(text.substring(0, mid), size) <= width) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    private static List<Segment> segments(Component message) {
        List<Segment> out = new ArrayList<>();
        message.visit((style, text) -> {
            legacy(style, text, out);
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private static void legacy(Style style, String text, List<Segment> out) {
        int color = style.getColor() != null ? 0xFF000000 | style.getColor().getValue() : WHITE;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '§' && i + 1 < text.length()) {
                ChatFormatting format = ChatFormatting.getByCode(text.charAt(++i));
                if (format == null) continue;
                TextColor legacy = TextColor.fromLegacyFormat(format);
                if (legacy == null && format != ChatFormatting.RESET) continue;
                if (!run.isEmpty()) out.add(new Segment(run.toString(), color));
                run.setLength(0);
                color = legacy != null ? 0xFF000000 | legacy.getValue() : WHITE;
                continue;
            }
            if (c >= 0xE000 && c <= 0xF8FF || c == '§') continue;
            if (Character.isHighSurrogate(c) && i + 1 < text.length()) {
                i++;
                continue;
            }
            run.append(c);
        }
        if (!run.isEmpty()) out.add(new Segment(run.toString(), color));
    }
}
