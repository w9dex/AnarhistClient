package dev.core.command.commands;

import dev.core.command.Command;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Locale;

public class AltCommand extends Command {
    public AltCommand() {
        super("alt", ".alt [nick|random|back|list]", "Switch the offline account", "acc", "account", "nick");
    }

    @Override
    public void run(String[] args) {
        if (args.length == 0) {
            info("Now: " + dev.core.config.Accounts.current() + ", .alt <nick>");
            return;
        }
        String name = args[0];
        switch (name.toLowerCase(Locale.ROOT)) {
            case "back", "restore", "original" -> {
                if (dev.core.config.Accounts.restore()) info("Back on the launcher account: " + dev.core.config.Accounts.current());
                else info("Already on the launcher account");
                return;
            }
            case "list" -> {
                List<String> all = dev.core.config.Accounts.all();
                info(all.isEmpty() ? "No accounts yet, .alt <nick>" : "Accounts: " + String.join(", ", all));
                return;
            }
            case "random", "rand", "r" -> name = dev.core.config.Accounts.random();
            default -> {
            }
        }
        if (!dev.core.config.Accounts.login(name)) {
            error("Bad nick: 3-16 characters, only a-z, 0-9 and _");
            return;
        }
        info("Now " + name + (Minecraft.getInstance().level != null ? ", rejoin the server to use it" : ""));
    }


    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "random", "a random nick", "back", "the launcher account", "list", "every account");
        return out;
    }
}
