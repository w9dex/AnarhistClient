package dev.core.command.commands;

import dev.boot.Ruhtles;
import dev.core.command.Command;
import dev.features.chain.TaskChain;
import dev.ui.kit.Lang;

import java.util.Arrays;
import java.util.Locale;

public class ChainCommand extends Command {
    public ChainCommand() {
        super("chain", ".chain [run <name>|stop|list]", "Task Chain: opens the editor, runs or stops a chain", "chains", "tasks");
    }

    @Override
    public void run(String[] args) {
        TaskChain chain = Ruhtles.MODULES.get(TaskChain.class);
        String first = arg(args, 0).toLowerCase(Locale.ROOT);
        switch (first) {
            case "", "edit", "editor" -> TaskChain.openEditor();
            case "stop" -> {
                chain.setEnabled(false);
                info(Lang.tr("Chain stopped"));
            }
            case "list" -> info(chain.listNames());
            case "run", "start" -> {
                String name = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                if (name.isBlank()) name = chain.selected();
                if (!chain.start(name)) error(Lang.tr("No chain with that name") + ": " + chain.listNames());
            }
            default -> {
                String name = String.join(" ", args);
                if (!chain.start(name)) usage(syntax);
            }
        }
    }
}
