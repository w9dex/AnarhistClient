package dev.core.command;

import dev.game.ChatUtil;

import java.util.List;
import java.util.Locale;

public abstract class Command {
    public final String name;
    public final String syntax;
    public final String description;
    private final List<String> aliases;

    protected Command(String name, String syntax, String description, String... aliases) {
        this.name = name;
        this.syntax = syntax;
        this.description = description;
        this.aliases = List.of(aliases);
    }

    public abstract void run(String[] args);

    public List<String> aliases() {
        return aliases;
    }

    public boolean hidden() {
        return false;
    }

    public boolean matches(String word) {
        String lower = word.toLowerCase(Locale.ROOT);
        return name.equals(lower) || aliases.contains(lower);
    }

    public List<String[]> suggestions(String[] words, int index) {
        return List.of();
    }

    protected static boolean is(String word, String... any) {
        for (String a : any) if (a.equals(word)) return true;
        return false;
    }

    protected static void add(List<String[]> out, String... pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) out.add(new String[] { pairs[i], pairs[i + 1] });
    }

    protected static void modules(List<String[]> out) {
        for (dev.core.module.Module module : dev.boot.Ruhtles.MODULES.getAll()) {
            if (dev.boot.Ruhtles.MODULES.available(module)) out.add(new String[] { module.name, module.bind.isBound() ? module.bind.keyName() : null });
        }
    }

    protected static void keys(List<String[]> out) {
        for (String name : List.of("r", "f", "g", "h", "j", "k", "v", "x", "z", "c", "b", "n", "m", "f1", "f2", "f3", "f4", "f5", "f6", "f7", "f8",
            "f9", "f10", "f11", "f12", "rshift", "lshift", "rctrl", "lctrl", "ralt", "lalt", "insert", "delete", "home", "end", "pgup", "pgdn",
            "grave", "caps", "tab", "mouse4", "mouse5")) {
            out.add(new String[] { name, null });
        }
    }

    protected static void players(List<String[]> out) {
        var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
        if (connection == null) return;
        for (var info : connection.getOnlinePlayers()) out.add(new String[] { info.getProfile().name(), null });
    }

    protected static String arg(String[] args, int index) {
        return index < args.length ? args[index] : "";
    }

    protected static void usage(String syntax) {
        error("Usage: " + syntax);
    }

    public static void info(String message) {
        ChatUtil.info(message);
    }

    public static void error(String message) {
        ChatUtil.error(message);
    }

    public static void line(String text, String note) {
        ChatUtil.line(text, note);
    }
}
