package dev.core.command.commands;

import dev.boot.Ruhtles;
import dev.core.command.Command;
import dev.core.event.game.TickEvent;
import dev.features.visuals.screen.ClickGui;
import dev.core.event.bus.EventHandler;

public class GuiCommand extends Command {
    private boolean open;

    public GuiCommand() {
        super("gui", ".gui", "Open the ClickGUI", "clickgui");
    }

    @Override
    public void run(String[] args) {
        open = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!open) return;
        open = false;
        ClickGui gui = Ruhtles.MODULES.get(ClickGui.class);
        if (gui.isEnabled()) gui.setEnabled(false);
        gui.setEnabled(true);
    }
}
