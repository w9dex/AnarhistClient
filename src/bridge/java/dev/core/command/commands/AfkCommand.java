package dev.core.command.commands;

import dev.core.command.Command;
import dev.features.afk.AfkGuard;
import dev.game.combat.CombatTag;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;

import java.util.Locale;

public class AfkCommand extends Command {
    public AfkCommand() {
        super("afk", ".afk <test|status|id|leave|stop|pvp>", "AFK Guard: test the messengers, see the state, take the Telegram chat id", "guard");
    }

    @Override
    public void run(String[] args) {
        AfkGuard guard = AfkGuard.get();
        if (guard == null) return;
        Minecraft mc = Minecraft.getInstance();
        switch (arg(args, 0).toLowerCase(Locale.ROOT)) {
            case "test" -> {
                info(Lang.tr("Sending a test message..."));
                guard.test(error -> mc.execute(() -> {
                    if (error == null) info(Lang.tr("Test message sent"));
                    else error(error);
                }));
            }
            case "id" -> {
                String chat = guard.telegramChatFromBot();
                if (chat == null) error(Lang.tr("Turn on AFK Guard with Telegram and the bot token, write anything to your bot, then type .afk id again"));
                else {
                    guard.useTelegramChat(chat);
                    info(Lang.format("Chat id set: %s", chat));
                }
            }
            case "leave" -> guard.beginLeave(Lang.tr("Asked by command"));
            case "stop" -> {
                AfkGuard.stopAutomation();
                info(Lang.tr("All automation stopped"));
            }
            case "pvp" -> {
                CombatTag tag = CombatTag.get();
                if (!tag.tagged()) info(Lang.tr("Not in PvP mode, leaving is safe"));
                else {
                    float left = tag.secondsLeft();
                    info(Lang.format("PvP mode (%s): %s", tag.source(), left < 0 ? Lang.tr("no timer") : String.format(Locale.ROOT, "%.0fs", left)));
                }
            }
            case "", "status" -> {
                for (String line : guard.report().split("\n")) info(line);
            }
            default -> usage(syntax);
        }
    }
}
