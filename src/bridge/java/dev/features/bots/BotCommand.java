package dev.features.bots;

import dev.core.command.Command;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.features.bots.store.BotAccount;
import dev.features.bots.store.BotAccountStore;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** .bot: the bot sessions from chat. */
public final class BotCommand extends Command {
    private boolean openScreen;

    public BotCommand() {
        super("bot", ".bot [add|gen|remove|connect|disconnect|swap|back|list|say|auto] ...", "Extra accounts on the same server", "bots");
    }

    @Override
    public void run(String[] args) {
        BotManager manager = BotManager.get();
        if (args.length == 0 || is(args[0], "menu", "gui")) {
            openScreen = true;
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String nick = arg(args, 1);
        switch (sub) {
            case "add" -> {
                if (nick.isEmpty()) {
                    usage(".bot add <nick> [password]");
                    return;
                }
                BotAccount account = BotAccountStore.add(nick);
                if (account == null) {
                    error("Bad nick: 3-16 characters, only a-z, 0-9 and _");
                    return;
                }
                if (args.length > 2) BotAccountStore.update(account.nickname, a -> a.password = args[2]);
                info("Saved bot " + account.nickname);
            }
            case "gen", "generate", "random" -> {
                int count = Math.clamp(parse(nick, 1), 1, 20);
                List<String> made = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    BotAccount account = BotAccountStore.add(BotAccountStore.generate());
                    if (account != null) made.add(account.nickname);
                }
                info("Generated: " + String.join(", ", made));
            }
            case "remove", "del", "delete" -> {
                BotSession running = manager.find(nick);
                if (running != null && !running.isPrimary()) manager.stop(running, true);
                info(BotAccountStore.remove(nick) ? "Removed " + nick : "No saved bot " + nick);
            }
            case "connect", "join", "c" -> {
                if (is(nick, "all", "*")) {
                    for (BotAccount a : BotAccountStore.all()) if (manager.find(a.nickname) == null) manager.start(a, false);
                    return;
                }
                BotAccount account = BotAccountStore.find(nick);
                if (account == null) account = BotAccountStore.add(nick);
                if (account == null) {
                    error("Bad nick: 3-16 characters, only a-z, 0-9 and _");
                    return;
                }
                manager.start(account, is(arg(args, 2), "swap", "s"));
            }
            case "disconnect", "leave", "dc", "stop" -> {
                if (is(nick, "all", "*")) {
                    manager.stopAllBots();
                    info("All bots disconnected");
                    return;
                }
                BotSession session = manager.find(nick);
                if (session == null) error(nick + " is not running");
                else manager.stop(session, true);
            }
            case "swap", "control", "play", "s" -> {
                BotSession session = manager.find(nick);
                if (session == null) error(nick + " is not running");
                else BotControl.switchTo(session);
            }
            case "back", "main" -> {
                BotSession primary = manager.primary();
                if (primary == null) error("No main session");
                else BotControl.switchTo(primary);
            }
            case "list", "ls" -> list(manager);
            case "say", "chat" -> {
                String text = String.join(" ", Arrays.copyOfRange(args, Math.min(2, args.length), args.length));
                if (text.isEmpty()) {
                    usage(".bot say <nick|all> <text>");
                    return;
                }
                if (is(nick, "all", "*")) info("Sent by " + manager.sayAll(text) + " bot(s)");
                else {
                    BotSession session = manager.find(nick);
                    if (session == null) error(nick + " is not running");
                    else manager.say(session, text);
                }
            }
            case "auto", "autojoin" -> {
                BotAccount account = BotAccountStore.find(nick);
                if (account == null) {
                    error("No saved bot " + nick);
                    return;
                }
                boolean on = !account.autoJoin;
                BotAccountStore.update(account.nickname, a -> a.autoJoin = on);
                info(account.nickname + (on ? " joins together with you" : " no longer joins automatically"));
            }
            case "view", "distance" -> {
                BotSession.backgroundViewDistance = Math.clamp(parse(nick, 2), 2, 32);
                for (BotSession s : manager.sessions()) s.sendClientInformation();
                info("Background view distance: " + BotSession.backgroundViewDistance);
            }
            default -> usage(syntax);
        }
    }

    private static void list(BotManager manager) {
        List<BotAccount> saved = BotAccountStore.all();
        if (manager.sessions().isEmpty() && saved.isEmpty()) {
            info("No bots yet: .bot add <nick> or .bot gen");
            return;
        }
        for (BotSession s : manager.sessions()) info((s.isPrimary() ? "* " : "") + s.nickname() + " - " + s.status());
        for (BotAccount a : saved) if (manager.find(a.nickname) == null) info(a.nickname + " - saved" + (a.autoJoin ? ", auto" : ""));
    }

    private static int parse(String s, int fallback) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!openScreen) return;
        openScreen = false;
        openCard();
    }

    /** Opens the ClickGUI on its bots card (the only bots UI). */
    public static void openCard() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof dev.ui.clickgui.ClickGuiScreen screen) {
            screen.showBots();
            return;
        }
        dev.features.visuals.screen.ClickGui gui = dev.boot.Ruhtles.MODULES.get(dev.features.visuals.screen.ClickGui.class);
        if (gui == null) return;
        dev.ui.clickgui.ClickGuiScreen.openBotsNext = true;
        gui.toggle();
    }

    @Override
    public List<String[]> suggestions(String[] words, int index) {
        List<String[]> out = new ArrayList<>();
        if (index == 0) {
            add(out, "add", "save a nick", "gen", "generate nicks", "remove", "forget a nick", "connect", "join the server", "disconnect", "leave",
                "swap", "play as a bot", "back", "the main account", "list", "every bot", "say", "chat as a bot", "auto", "join with you",
                "view", "background view distance");
            return out;
        }
        if (index == 1) {
            String sub = words[0].toLowerCase(Locale.ROOT);
            if (is(sub, "connect", "disconnect", "say", "join", "leave", "stop")) out.add(new String[] { "all", null });
            if (is(sub, "swap", "control", "play", "disconnect", "leave", "stop", "say", "dc", "s")) {
                for (BotSession s : BotManager.get().sessions()) out.add(new String[] { s.nickname(), s.status() });
            } else if (is(sub, "connect", "join", "remove", "del", "auto", "c")) {
                for (BotAccount a : BotAccountStore.all()) out.add(new String[] { a.nickname, null });
            }
        }
        return out;
    }
}
