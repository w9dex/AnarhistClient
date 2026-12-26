package dev.core.hide;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.command.ICommand;
import baritone.api.command.registry.Registry;

import java.util.ArrayList;
import java.util.List;

/**
 * Silences Baritone on {@code .unhook}. Its own classes are referenced here, so the caller must confirm Baritone is on
 * the classpath (via {@code Class.forName("baritone.api.BaritoneAPI")}) before touching this helper.
 *
 * <p>For every live instance: cancel all pathing, then unregister every command from its command manager so the chat
 * command system executes nothing. The logger is replaced with a no-op so nothing Baritone-shaped reaches chat either.
 */
public final class BaritoneOff {
    private BaritoneOff() {
    }

    public static void shutdown() {
        try {
            BaritoneAPI.getSettings().logger.value = message -> {
            };
        } catch (Throwable ignored) {
        }
        List<IBaritone> instances;
        try {
            instances = new ArrayList<>(BaritoneAPI.getProvider().getAllBaritones());
        } catch (Throwable missing) {
            return;
        }
        for (IBaritone baritone : instances) {
            try {
                baritone.getPathingBehavior().cancelEverything();
            } catch (Throwable ignored) {
            }
            try {
                Registry<ICommand> registry = baritone.getCommandManager().getRegistry();
                for (ICommand command : new ArrayList<>(registry.entries)) registry.unregister(command);
            } catch (Throwable ignored) {
            }
        }
    }
}
