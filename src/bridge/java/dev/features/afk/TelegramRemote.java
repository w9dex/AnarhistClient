package dev.features.afk;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.boot.Ruhtles;
import dev.features.chain.TaskChain;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

final class TelegramRemote {
    private final AfkGuard guard;
    private volatile @Nullable Thread thread;
    private volatile long offset;
    private volatile @Nullable String lastChat;
    private volatile @Nullable String lastChatName;

    TelegramRemote(AfkGuard guard) {
        this.guard = guard;
    }

    @Nullable String lastChat() {
        return lastChat;
    }

    @Nullable String lastChatName() {
        return lastChatName;
    }

    void restart() {
        stop();
        Thread t = new Thread(this::loop, "ruhtles-afk-telegram");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    void stop() {
        Thread t = thread;
        thread = null;
        if (t != null) t.interrupt();
    }

    private void loop() {
        boolean first = true;
        while (thread == Thread.currentThread()) {
            if (!guard.isEnabled() || !guard.telegramOn() || guard.token().isBlank()) {
                if (!sleep(3000)) return;
                continue;
            }
            JsonArray updates = Messenger.updates(guard.token(), offset);
            if (updates == null) {
                if (!sleep(5000)) return;
                continue;
            }
            for (JsonElement element : updates) {
                JsonObject update = element.getAsJsonObject();
                offset = Math.max(offset, update.get("update_id").getAsLong() + 1);
                if (!update.has("message")) continue;
                JsonObject message = update.getAsJsonObject("message");
                JsonObject chat = message.getAsJsonObject("chat");
                String chatId = chat.get("id").getAsString();
                lastChat = chatId;
                lastChatName = chat.has("username") ? "@" + chat.get("username").getAsString() : chat.has("first_name") ? chat.get("first_name").getAsString() : chatId;
                if (first || !message.has("text")) continue;
                if (!chatId.equals(guard.chatId().strip()) || !guard.remoteEnabled()) continue;
                handle(message.get("text").getAsString().strip());
            }
            first = false;
        }
    }

    private void handle(String text) {
        String command = text.split("\\s+")[0].toLowerCase(Locale.ROOT);
        int at = command.indexOf('@');
        if (at > 0) command = command.substring(0, at);
        Minecraft mc = Minecraft.getInstance();
        switch (command) {
            case "/status", "/s" -> mc.execute(() -> reply(guard.report(), false));
            case "/screen", "/screenshot", "/shot" -> mc.execute(() -> reply("📸 " + guard.report(), true));
            case "/leave", "/exit", "/quit" -> mc.execute(() -> {
                if (mc.player == null) {
                    reply(Lang.tr("Not in a world"), false);
                    return;
                }
                reply("🚪 " + Lang.tr("Leaving; in PvP mode it waits until the mode is over"), false);
                guard.remoteLeave();
            });
            case "/stop" -> mc.execute(() -> {
                AfkGuard.stopAutomation();
                reply("⏹ " + Lang.tr("All automation stopped"), false);
            });
            case "/chain" -> mc.execute(() -> {
                TaskChain chain = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(TaskChain.class);
                String arg = text.contains(" ") ? text.substring(text.indexOf(' ') + 1).strip() : "";
                if (chain == null) return;
                if (arg.isEmpty()) {
                    reply(chain.isEnabled() ? "⛓ " + chain.statusLine() : "⛓ " + Lang.tr("No chain is running") + "\n" + chain.listNames(), false);
                    return;
                }
                reply(chain.start(arg) ? "▶ " + chain.statusLine() : "❌ " + Lang.tr("No chain with that name") + "\n" + chain.listNames(), false);
            });
            default -> reply("🛡 AFK Guard\n/status — " + Lang.tr("health, place, PvP mode") + "\n/screen — " + Lang.tr("picture of the game")
                + "\n/leave — " + Lang.tr("leave the server safely") + "\n/stop — " + Lang.tr("stop all automation") + "\n/chain [name] — " + Lang.tr("run a task chain"), false);
        }
    }

    private void reply(String text, boolean picture) {
        Messenger.Target own = new Messenger.Target(true, guard.token(), guard.chatId(), false, "");
        Messenger.send(own, text, picture, null);
    }

    private static boolean sleep(long ms) {
        try {
            Thread.sleep(ms);
            return true;
        } catch (InterruptedException e) {
            return false;
        }
    }
}
