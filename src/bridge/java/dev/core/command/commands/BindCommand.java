package dev.core.command.commands;

import dev.boot.Ruhtles;
import dev.core.command.Command;
import dev.core.command.CommandManager;
import dev.core.module.Module;
import dev.features.visuals.screen.ClickGui;
import dev.core.module.setting.KeybindSetting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class BindCommand extends Command {
    public BindCommand() {
        super("bind", ".bind add <module> <key>", "Bind keys to modules", "b");
    }

    @Override
    public void run(String[] args) {
        if (args.length == 0) {
            usage(".bind add <module> <key>, .bind remove <module>, .bind list, .bind clear");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "add", "set" -> {
                if (args.length < 3) usage(".bind add <module> <key>");
                else bind(args[1], args[2]);
            }
            case "remove", "del", "delete", "unbind" -> {
                if (args.length < 2) {
                    usage(".bind remove <module>");
                    return;
                }
                Module module = module(args[1]);
                if (module == null) return;
                module.bind.set(KeybindSetting.NONE);
                Ruhtles.CONFIGS.saveIfDirty();
                info("Unbound " + module.name);
            }
            case "list" -> list();
            case "clear" -> {
                for (Module module : Ruhtles.MODULES.getAll()) {
                    if (!(module instanceof ClickGui)) module.bind.set(KeybindSetting.NONE);
                }
                Ruhtles.CONFIGS.saveIfDirty();
                info("Unbound every module but the ClickGUI");
            }
            default -> {
                if (args.length >= 2) bind(args[0], args[1]);
                else usage(".bind <module> <key>");
            }
        }
    }

    private static Module module(String name) {
        Module module = CommandManager.findModule(name);
        if (module == null) error("No module called " + name);
        return module;
    }

    private static void bind(String moduleName, String keyName) {
        Module module = module(moduleName);
        if (module == null) return;
        int key = CommandManager.parseKey(keyName);
        if (key == KeybindSetting.NONE) {
            error("Unknown key " + keyName + ", try names like r, f6, rshift, insert, grave");
            return;
        }
        for (Module other : Ruhtles.MODULES.getAll()) {
            if (other != module && other.bind.matches(key)) {
                other.bind.set(KeybindSetting.NONE);
                info(other.name + " was on that key and got unbound");
            }
        }
        module.bind.set(key);
        Ruhtles.CONFIGS.saveIfDirty();
        info("Bound " + module.name + " to " + module.bind.keyName());
    }

    private static void list() {
        List<Module> bound = new ArrayList<>();
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module.bind.isBound()) bound.add(module);
        }
        if (bound.isEmpty()) {
            info("No module has a key");
            return;
        }
        info("Binds:");
        for (Module module : bound) line("  " + module.name + " ", module.bind.keyName());
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) {
            add(out, "add", "bind a key", "remove", "unbind a module", "list", "every bind", "clear", "unbind everything but the menu");
            modules(out);
        } else if (index == 1 && is(first, "add", "set", "remove", "del", "delete", "unbind")) {
            modules(out);
        } else if ((index == 2 && is(first, "add", "set")) || (index == 1 && dev.core.command.CommandManager.findModule(words[0]) != null)) {
            keys(out);
        }
        return out;
    }
}
