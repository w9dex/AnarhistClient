package dev.core.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.boot.Ruhtles;
import dev.core.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class VanillaCommands {
    private static CommandDispatcher<ClientSuggestionProvider> dispatcher;
    private static int builtFor = -1;

    private VanillaCommands() {
    }

    public static boolean isDotCommand(String text) {
        if (!dev.core.hide.Hooks.active) return false;
        return text.startsWith(CommandManager.PREFIX) && text.length() > CommandManager.PREFIX.length()
            && Character.isLetter(text.codePointAt(CommandManager.PREFIX.length()));
    }

    public static boolean startsDot(String text) {
        // Panic ({@code .unhook}): our command highlighting and tab-complete read this; off means chat falls back to
        // vanilla behaviour, so typing the prefix suggests and colours nothing of ours.
        if (!dev.core.hide.Hooks.active) return false;
        return text.startsWith(CommandManager.PREFIX) && !text.startsWith(CommandManager.PREFIX + CommandManager.PREFIX);
    }

    public static CommandDispatcher<ClientSuggestionProvider> dispatcher() {
        List<Command> commands = Ruhtles.COMMANDS.getAll();
        if (dispatcher == null || builtFor != commands.size()) {
            dispatcher = new CommandDispatcher<>();
            for (Command command : commands) {
                if (command.hidden()) continue;
                LiteralCommandNode<ClientSuggestionProvider> node = dispatcher.register(literal(command.name));
                for (String alias : command.aliases()) dispatcher.register(LiteralArgumentBuilder.<ClientSuggestionProvider>literal(alias).redirect(node));
            }
            builtFor = commands.size();
        }
        return dispatcher;
    }

    private static LiteralArgumentBuilder<ClientSuggestionProvider> literal(String name) {
        return LiteralArgumentBuilder.<ClientSuggestionProvider>literal(name)
            .executes(context -> 0)
            .then(RequiredArgumentBuilder.<ClientSuggestionProvider, String>argument("args", StringArgumentType.greedyString())
                .suggests((context, builder) -> suggest(name, builder))
                .executes(context -> 0));
    }

    private static CompletableFuture<Suggestions> suggest(String command, SuggestionsBuilder builder) {
        String rest = builder.getRemaining();
        String[] words = rest.split(" ", -1);
        int index = words.length - 1;
        String typed = words[index].toLowerCase(Locale.ROOT);
        SuggestionsBuilder last = builder.createOffset(builder.getStart() + rest.lastIndexOf(' ') + 1);
        for (String[] option : options(command, words, index)) {
            if (option[0].toLowerCase(Locale.ROOT).startsWith(typed)) {
                if (option[1] == null) last.suggest(option[0]);
                else last.suggest(option[0], Component.literal(option[1]));
            }
        }
        return last.buildFuture();
    }

    private static List<String[]> options(String command, String[] words, int index) {
        Command c = Ruhtles.COMMANDS.get(command);
        return c == null ? List.of() : c.suggestions(words, index);
    }

    private static boolean suggested(Command command, List<String> before, String word) {
        String[] words = new String[before.size() + 1];
        for (int k = 0; k < before.size(); k++) words[k] = before.get(k);
        words[before.size()] = word;
        try {
            for (String[] option : command.suggestions(words, before.size())) if (option[0].equalsIgnoreCase(word)) return true;
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private static final java.util.Set<String> ACTIONS = java.util.Set.of("add", "set", "remove", "del", "delete", "unbind", "list", "clear",
        "load", "bind", "servers", "off", "stop", "random", "rand", "back", "restore");

    public static net.minecraft.util.FormattedCharSequence highlight(String text, String visible, int offset) {
        int[] colors = new int[text.length()];
        java.util.Arrays.fill(colors, 0xFFE0E0E0);
        if (!text.isEmpty()) colors[0] = dev.ui.kit.Theme.accentAt(0);
        int index = 0;
        Command command = null;
        List<String> before = new ArrayList<>();
        int i = CommandManager.PREFIX.length();
        while (i < text.length()) {
            if (text.charAt(i) == ' ') {
                i++;
                continue;
            }
            int end = text.indexOf(' ', i);
            if (end < 0) end = text.length();
            String word = text.substring(i, end);
            int color;
            if (index == 0 && Ruhtles.COMMANDS.get(word) != null) {
                command = Ruhtles.COMMANDS.get(word);
                for (int k = i; k < end; k++) colors[k] = dev.ui.kit.Theme.accentAt(k * 0.07f);
                index++;
                i = end;
                continue;
            }
            if (index == 0) color = 0xFFFF5A5A;
            else if (CommandManager.findModule(word) != null) color = 0xFF7CFF8A;
            else if (word.startsWith("~") || word.matches("-?[0-9.]+")) color = 0xFFC88CFF;
            else if (command != null && suggested(command, before, word)) color = 0xFF5AE8FF;
            else if (ACTIONS.contains(word.toLowerCase(Locale.ROOT))) color = 0xFF5AE8FF;
            else color = 0xFFE0E0E0;
            for (int k = i; k < end; k++) colors[k] = color;
            before.add(word);
            index++;
            i = end;
        }
        List<net.minecraft.util.FormattedCharSequence> parts = new ArrayList<>();
        int start = 0;
        for (int k = 1; k <= visible.length(); k++) {
            int at = offset + k;
            int color = colors[Math.min(colors.length - 1, offset + start)];
            boolean split = k == visible.length() || at >= colors.length || colors[at] != color;
            if (!split) continue;
            parts.add(net.minecraft.util.FormattedCharSequence.forward(visible.substring(start, k),
                net.minecraft.network.chat.Style.EMPTY.withColor(color & 0xFFFFFF)));
            start = k;
        }
        return net.minecraft.util.FormattedCharSequence.composite(parts);
    }
}
