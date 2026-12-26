package dev.core.command.commands;

import dev.boot.Ruhtles;
import dev.core.command.Command;

public class HelpCommand extends Command {
    public HelpCommand() {
        super("help", ".help", "List the commands", "h", "?");
    }

    @Override
    public void run(String[] args) {
        info("Commands:");
        for (Command command : Ruhtles.COMMANDS.getAll()) if (!command.hidden()) line("  " + command.syntax, "  " + command.description);
    }
}
