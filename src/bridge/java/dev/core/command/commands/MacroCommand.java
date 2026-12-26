package dev.core.command.commands;

import dev.core.command.Command;
import dev.core.command.CommandManager;
import dev.core.module.setting.KeybindSetting;
import dev.features.misc.Macros;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class MacroCommand extends Command {
    public MacroCommand() {
        super("macro", ".macro add <key> <text>", "Keys that send commands or messages, split parts with ;", "macros", "m");
    }

    @Override
    public void run(String[] args) {
        String action = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "add", "set" -> {
                if (args.length < 3) {
                    usage(".macro add <key> <text>, e.g. .macro add h /home; /heal");
                    return;
                }
                int key = CommandManager.parseKey(args[1]);
                if (key == KeybindSetting.NONE) {
                    error("Unknown key " + args[1] + ", try names like h, f6, rshift, mouse4");
                    return;
                }
                String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                Macros.add(key, text);
                info("Macro on " + new KeybindSetting("", key).keyName() + ": " + text);
            }
            case "remove", "del", "delete" -> {
                if (args.length < 2) {
                    usage(".macro remove <number|key>");
                    return;
                }
                try {
                    Macros.Macro m = Macros.removeAt(Integer.parseInt(args[1]));
                    if (m == null) error("No macro number " + args[1] + ", see .macro list");
                    else info("Removed " + m.keyName() + ": " + m.text());
                    return;
                } catch (NumberFormatException ignored) {
                }
                int key = CommandManager.parseKey(args[1]);
                int removed = key == KeybindSetting.NONE ? 0 : Macros.removeKey(key);
                if (removed == 0) error("No macro on " + args[1]);
                else info("Removed " + removed + " macro(s) on " + new KeybindSetting("", key).keyName());
            }
            case "clear" -> {
                Macros.clear();
                info("All macros removed");
            }
            default -> {
                List<Macros.Macro> all = Macros.all();
                if (all.isEmpty()) {
                    info("No macros yet, .macro add <key> <text>");
                    return;
                }
                info("Macros (the Macros module has to be on):");
                for (int i = 0; i < all.size(); i++) {
                    info((i + 1) + ". " + all.get(i).keyName() + " -> " + all.get(i).text());
                }
            }
        }
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "add", "a key that sends a text", "remove", "remove by number or key", "list", "every macro", "clear", "remove all");
        else if (index == 1 && is(first, "add", "set")) keys(out);
        else if (index == 1 && is(first, "remove", "del", "delete")) {
            java.util.List<Macros.Macro> all = Macros.all();
            for (int i = 0; i < all.size(); i++) out.add(new String[] { String.valueOf(i + 1), all.get(i).keyName() + ": " + all.get(i).text() });
        }
        return out;
    }
}
