package dev.core.command.commands;

import dev.core.command.Command;
import dev.core.command.CommandManager;

public class PrefixCommand extends Command {
    public PrefixCommand() {
        super("prefix", ".prefix <character>", "Change the character commands start with");
    }

    @Override
    public void run(String[] args) {
        if (args.length == 0) {
            info("The prefix is " + CommandManager.PREFIX + ", change it with " + CommandManager.PREFIX + "prefix <character>");
            return;
        }
        String wanted = args[0];
        if (!CommandManager.validPrefix(wanted)) {
            error("The prefix is one character that is no letter, digit or /, like . , ! # $ - ;");
            return;
        }
        CommandManager.setPrefix(wanted);
        info("Commands now start with " + wanted + ", like " + wanted + "help");
    }
}
