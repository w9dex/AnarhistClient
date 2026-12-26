package dev.core.command.commands;

import dev.core.command.Command;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.features.multi.MultiAccount;

public class MultiCommand extends Command {
    private boolean openScreen;

    public MultiCommand() {
        super("multi", ".multi", "Open the multi-account panel", "bots", "ma");
    }

    @Override
    public void run(String[] args) {
        MultiAccount module = MultiAccount.get();
        if (module == null) {
            error("MultiAccount module not found");
            return;
        }
        if (!module.isEnabled()) module.setEnabled(true);
        openScreen = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!openScreen) return;
        openScreen = false;
        MultiAccount module = MultiAccount.get();
        if (module != null) module.openScreen();
    }
}
