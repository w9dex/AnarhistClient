package dev.core.command;

import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.command.commands.AltCommand;
import dev.core.command.commands.BindCommand;
import dev.core.command.commands.ConfigCommand;
import dev.core.command.commands.GpsCommand;
import dev.core.command.commands.FriendCommand;
import dev.core.command.commands.MacroCommand;
import dev.core.command.commands.GuiCommand;
import dev.core.command.commands.HelpCommand;
import dev.core.command.commands.ProxyCommand;
import dev.core.event.game.SendMessageEvent;
import dev.core.module.Module;
import dev.core.module.setting.KeybindSetting;
import dev.core.event.bus.EventHandler;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CommandManager {
    public static volatile String PREFIX = loadPrefix();

    private static final java.nio.file.Path PREFIX_FILE = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
        .resolve("ruhtles").resolve("prefix.txt");

    private static String loadPrefix() {
        try {
            java.nio.file.Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("ruhtles").resolve("prefix.txt");
            if (java.nio.file.Files.isRegularFile(file)) {
                String saved = java.nio.file.Files.readString(file).trim();
                if (validPrefix(saved)) return saved;
            }
        } catch (Exception ignored) {
        }
        return ".";
    }

    public static boolean validPrefix(String prefix) {
        if (prefix == null || prefix.length() != 1) return false;
        char c = prefix.charAt(0);
        return c != '/' && !Character.isLetterOrDigit(c) && !Character.isWhitespace(c);
    }

    public static void setPrefix(String prefix) {
        PREFIX = prefix;
        try {
            java.nio.file.Files.createDirectories(PREFIX_FILE.getParent());
            java.nio.file.Files.writeString(PREFIX_FILE, prefix);
        } catch (Exception ignored) {
        }
    }

    static final Map<String, String> KEY_ALIASES = Map.ofEntries(
        Map.entry("rshift", "right.shift"), Map.entry("lshift", "left.shift"), Map.entry("shift", "left.shift"),
        Map.entry("rctrl", "right.control"), Map.entry("lctrl", "left.control"), Map.entry("ctrl", "left.control"),
        Map.entry("rcontrol", "right.control"), Map.entry("lcontrol", "left.control"),
        Map.entry("ralt", "right.alt"), Map.entry("lalt", "left.alt"), Map.entry("alt", "left.alt"),
        Map.entry("ins", "insert"), Map.entry("del", "delete"), Map.entry("esc", "escape"),
        Map.entry("pgup", "page.up"), Map.entry("pageup", "page.up"), Map.entry("pgdn", "page.down"), Map.entry("pagedown", "page.down"),
        Map.entry("caps", "caps.lock"), Map.entry("capslock", "caps.lock"), Map.entry("backspace", "backspace"),
        Map.entry("up", "up"), Map.entry("down", "down"), Map.entry("left", "left"), Map.entry("right", "right"),
        Map.entry("grave", "grave.accent"), Map.entry("tilde", "grave.accent"), Map.entry("`", "grave.accent")
    );

    private final List<Command> commands = new ArrayList<>();

    public CommandManager() {
        add(new BindCommand());
        add(new FriendCommand());
        add(new MacroCommand());
        add(new dev.core.command.commands.NeuralCommand());
        add(new dev.features.events.MarkCommand());
        add(new ProxyCommand());
        add(new GuiCommand());
        add(new ConfigCommand());
        add(new GpsCommand());
        add(new dev.core.command.commands.ProfileCommand());
        add(new dev.core.command.commands.AfkCommand());
        add(new dev.core.command.commands.ChainCommand());
        add(new AltCommand());
        add(new dev.features.bots.BotCommand());
        add(new dev.core.command.commands.PrefixCommand());
        add(new dev.core.command.commands.CherryDebugCommand());
        add(new dev.core.command.commands.RcdCommand());
        add(new dev.core.command.commands.UnhookCommand());
        add(new dev.features.warden.LooterCommand());
        add(new dev.core.command.commands.MultiCommand());
        add(new HelpCommand());
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    private void add(Command command) {
        commands.add(command);
        Ruhtles.EVENT_BUS.subscribe(command);
    }

    /** Commands added at runtime (user scripts). False if the name is taken. */
    public boolean register(Command command) {
        if (get(command.name) != null) return false;
        add(command);
        return true;
    }

    public void unregister(Command command) {
        if (commands.remove(command)) Ruhtles.EVENT_BUS.unsubscribe(command);
    }

    public List<Command> getAll() {
        return Collections.unmodifiableList(commands);
    }

    public @Nullable Command get(String word) {
        for (Command command : commands) {
            if (command.matches(word)) return command;
        }
        return null;
    }

    @EventHandler
    private void onSend(SendMessageEvent event) {
        // Panic ({@code .unhook}): stop dispatching our commands. Commands do not go through the event bus kill switch,
        // so gate them here. We return without cancelling, so a line like ".foo" is left to pass as ordinary chat
        // rather than being swallowed — only our command dispatch is disabled, never normal chat.
        if (!dev.core.hide.Hooks.active) return;
        String prefix = PREFIX;
        boolean prefixed = event.message.startsWith(prefix) && event.message.length() > prefix.length()
            && Character.isLetterOrDigit(event.message.codePointAt(prefix.length()));
        String line = prefixed ? event.message.substring(prefix.length()).strip() : event.message.strip();
        if (!prefixed && !line.equalsIgnoreCase("cfg dir")) return;
        event.setCancelled(true);

        String[] words = line.split("\\s+");
        Command command = get(words[0]);
        if (command == null) {
            Command near = nearest(words[0]);
            Command.error("Unknown command " + PREFIX + words[0] + (near != null ? ", did you mean " + PREFIX + near.name + "?" : ", try " + PREFIX + "help"));
            return;
        }
        try {
            command.run(Arrays.copyOfRange(words, 1, words.length));
        } catch (RuntimeException e) {
            Command.error("Command failed: " + e.getMessage());
        }
    }

    private @Nullable Command nearest(String word) {
        String typed = word.toLowerCase(Locale.ROOT);
        Command best = null;
        int bestDistance = 3;
        for (Command command : commands) {
            if (command.hidden()) continue;
            int distance = distance(typed, command.name.toLowerCase(Locale.ROOT));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = command;
            }
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    public static int parseKey(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        String path = KEY_ALIASES.getOrDefault(lower, lower);
        if (path.startsWith("numpad") && path.length() > 6) path = "keypad." + path.substring(6);
        try {
            InputConstants.Key key = InputConstants.getKey("key.keyboard." + path);
            if (key.getType() == InputConstants.Type.KEYBOARD && key != InputConstants.UNKNOWN) return key.getValue();
        } catch (IllegalArgumentException ignored) {
        }
        return KeybindSetting.NONE;
    }

    public static @Nullable Module findModule(String name) {
        String wanted = normalize(name);
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (normalize(module.name).equals(wanted)) return module;
            for (String alias : module.aliases()) {
                if (normalize(alias).equals(wanted)) return module;
            }
        }
        return null;
    }

    public static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "");
    }
}
