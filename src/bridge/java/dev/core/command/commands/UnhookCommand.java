package dev.core.command.commands;

import dev.boot.Ruhtles;
import dev.core.command.Command;
import dev.core.config.ConfigManager;
import dev.core.hide.Hooks;
import dev.core.hide.LogCleaner;
import dev.core.hide.Stash;
import dev.core.module.Module;
import dev.features.bots.BotManager;
import dev.ui.clickgui.ClickGuiScreen;
import dev.ui.kit.Lang;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code .unhook} — a one-shot soft-unload / panic kill switch. A running JVM cannot drop mixins from memory, so this
 * instead makes the client go completely quiet and hides its data on disk until the next launch.
 *
 * <p>Order matters (see the inline notes): the current, pre-unhook config is written to the folder first, the folder is
 * moved away as-is, and only then is the running session torn down. Config saving is frozen the moment the switch is
 * thrown, so the stashed folder keeps the exact pre-unhook state and the next launch restores everything as it was.
 */
public final class UnhookCommand extends Command {
    public UnhookCommand() {
        super("unhook", ".unhook", "Panic: go silent and hide the client's data until the next launch", "panic", "kill");
    }

    @Override
    public boolean hidden() {
        return true;
    }

    @Override
    public void run(String[] args) {
        Minecraft mc = Minecraft.getInstance();

        // The one and only chat line: after this the client stays silent.
        info(Lang.tr("Unhooking: the client goes silent, its folder is hidden until the next launch"));

        // 1) Persist the CURRENT (pre-unhook) state so the stash captures everything as it is right now.
        ConfigManager configs = Ruhtles.CONFIGS;
        if (configs != null) {
            try {
                configs.saveIfDirty();
                configs.save(configs.current());
            } catch (RuntimeException ignored) {
            }
        }

        // 2) Freeze: the event bus drops everything and ConfigManager.save() becomes a no-op from here on, so nothing
        //    rewrites the folder after it is moved. Module onDisable() still runs below (it is called directly).
        Hooks.active = false;

        // 3) Move our data folders out of the way as-is, recording where they went for the next launch to restore.
        Path gameDir = FabricLoader.getInstance().getGameDir();
        Stash.hide(gameDir.resolve(Ruhtles.MOD_ID), gameDir.resolve("baritone"));

        // 4) Tear the running session down so nothing is observable right now.
        closeOurScreens(mc);
        disableAllModules();
        clearHud();
        stopBots();
        clearAccounts();
        stopBaritone();

        // 5) Best-effort log/crash-report cleanup.
        LogCleaner.clean(FabricLoader.getInstance().getGameDir());

        // 6) Wipe the whole chat (our one line included) a few seconds later.
        scheduleChatWipe(mc);
    }

    /**
     * Removes only OUR client chat lines (the gradient-prefixed messages, our {@code "Unhooking..."} line included) 5 s
     * after the switch is thrown, leaving server and player messages untouched. Runs on a plain daemon thread +
     * {@code mc.execute} because the event bus and our tick scheduler are already dead (Hooks.active is false), so
     * nothing bus- or tick-driven would ever fire. Guards against the Hud/chat being gone.
     */
    private static void scheduleChatWipe(Minecraft mc) {
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
            try {
                mc.execute(() -> removeOurMessages(mc));
            } catch (Throwable ignored) {
            }
        }, "ruhtles-chat-wipe");
        thread.setDaemon(true);
        thread.start();
    }

    private static void removeOurMessages(Minecraft mc) {
        try {
            if (mc.gui == null || mc.gui.hud == null) return;
            net.minecraft.client.gui.components.ChatComponent chat = mc.gui.hud.getChat();
            if (chat == null) return;
            java.util.List<net.minecraft.client.multiplayer.chat.GuiMessage> all =
                ((dev.mixin.bots.BotChatAccessor) chat).ruhtles$messages();
            boolean removed = all.removeIf(message -> dev.game.ChatUtil.isClientMessage(message.content()));
            if (removed) chat.rescaleChat(); // rebuilds the trimmed/wrapped lines from the surviving messages
        } catch (Throwable ignored) {
        }
    }

    /**
     * Closes only OUR screens, and only to a safe destination. Vanilla screens (title, pause, multiplayer...) are never
     * touched, and we never {@code setScreen(null)} at the menu where that would leave the window blank: an our-screen
     * sitting over the main menu is closed back to a fresh vanilla title screen instead.
     */
    private static void closeOurScreens(Minecraft mc) {
        try {
            if (mc.gui == null) return;
            net.minecraft.client.gui.screens.Screen screen = mc.gui.screen();
            if (screen instanceof ClickGuiScreen || screen instanceof dev.scripting.ScriptScreen) {
                mc.gui.setScreen(mc.level != null ? null : new net.minecraft.client.gui.screens.TitleScreen());
            } else if (screen instanceof dev.ui.clickgui.ProxyScreen) {
                // Both return to the vanilla parent they were opened over (never null while at the menu).
                screen.onClose();
            }
            // Any other screen is vanilla (or a bot/vanilla sub-screen): leave it exactly as it is.
        } catch (RuntimeException ignored) {
        }
    }

    /** Drops the in-memory alt and bot lists so the account/bot screens show nothing. On-disk data is stashed, not wiped. */
    private static void clearAccounts() {
        try {
            dev.core.config.Accounts.forget();
        } catch (Throwable ignored) {
        }
        try {
            dev.features.bots.store.BotAccountStore.forget();
        } catch (Throwable ignored) {
        }
    }

    private static void disableAllModules() {
        if (Ruhtles.MODULES == null) return;
        // Snapshot the currently enabled modules, then disable each so its onDisable() runs (ClickGui, HUD, visuals...).
        List<Module> enabled = new ArrayList<>();
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (module.isEnabled()) enabled.add(module);
        }
        for (Module module : enabled) {
            try {
                module.setEnabled(false);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void clearHud() {
        try {
            dev.ui.hud.Notifications.setEnabled(false);
        } catch (Throwable ignored) {
        }
    }

    private static void stopBots() {
        try {
            BotManager.get().stopAllBots();
            BotManager.get().disconnectAll();
        } catch (Throwable ignored) {
        }
    }

    private static void stopBaritone() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
        } catch (Throwable missing) {
            return;
        }
        try {
            dev.core.hide.BaritoneOff.shutdown();
        } catch (Throwable ignored) {
        }
    }
}
