package dev.features.misc;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.core.cloud.CloudApi;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.SendMessageEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.TextSetting;
import dev.game.ChatUtil;
import dev.ui.kit.Lang;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

/**
 * A chat between everyone who plays with ruhtles, on any server. Write a message with the prefix
 * (# by default) to send it there; "#online" lists who is on.
 */
public class IRC extends Module {
    private final TextSetting prefix = add(new TextSetting("Prefix", "Messages that start with this go to the client chat", "#", 3, "#"));
    private final BooleanSetting joins = add(new BooleanSetting("Show Joins", "Say when someone comes online or leaves", true));

    private volatile boolean running;
    private volatile List<String> online = List.of();
    private Thread thread;

    public IRC() {
        super("IRC", "A chat between everyone who plays with ruhtles, on any server. Write #message to send", Category.MISC);
    }

    @Override
    protected void onEnable() {
        running = true;
        thread = new Thread(this::loop, "Ruhtles IRC");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    protected void onDisable() {
        running = false;
        if (thread != null) thread.interrupt();
        online = List.of();
    }

    private static String me() {
        return Minecraft.getInstance().getUser().getName();
    }

    private void loop() {
        long since = -1;
        int failures = 0;
        boolean first = true;
        while (running) {
            try {
                JsonObject reply = CloudApi.poll(since, me());
                failures = 0;
                if (since >= 0) {
                    for (JsonElement element : reply.getAsJsonArray("messages")) {
                        JsonObject m = element.getAsJsonObject();
                        show(m.get("name").getAsString(), m.get("text").getAsString());
                    }
                }
                since = reply.get("last").getAsLong();
                List<String> now = new ArrayList<>();
                for (JsonElement element : reply.getAsJsonArray("online")) now.add(element.getAsString());
                if (!first && joins.isEnabled()) {
                    for (String name : now) if (!online.contains(name) && !name.equals(me())) system(Lang.format("%s is online", name));
                    for (String name : online) if (!now.contains(name) && !name.equals(me())) system(Lang.format("%s left", name));
                }
                if (first) system(Lang.format("Connected, %d online. Write %s before a message", now.size(), prefix.get()));
                first = false;
                online = now;
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                if (++failures == 3) system(Lang.tr("No connection to the client chat, retrying"));
                try {
                    Thread.sleep(Math.min(30_000, 2_000L * failures));
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
    }

    private static MutableComponent tag() {
        return Component.literal("IRC ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);
    }

    private static void show(String name, String text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.player == null) return;
            MutableComponent line = ChatUtil.prefix().copy().append(tag())
                .append(Component.literal(dev.features.misc.StreamerMode.filter(name)).withStyle(ChatFormatting.AQUA))
                .append(Component.literal(": " + text).withStyle(ChatFormatting.WHITE));
            mc.gui.hud.getChat().addClientSystemMessage(line);
        });
    }

    private static void system(String text) {
        Minecraft.getInstance().execute(() -> {
            if (Minecraft.getInstance().player != null) ChatUtil.info("IRC: " + text);
        });
    }

    @EventHandler
    private void onSend(SendMessageEvent event) {
        String p = prefix.get();
        if (p.isEmpty() || !event.message.startsWith(p)) return;
        event.setCancelled(true);
        String text = event.message.substring(p.length()).trim();
        if (text.isEmpty()) return;
        if (text.equalsIgnoreCase("online")) {
            List<String> names = new ArrayList<>();
            for (String n : online) names.add(dev.features.misc.StreamerMode.filter(n));
            ChatUtil.info("IRC: " + Lang.format("%d online", names.size()) + (names.isEmpty() ? "" : ": " + String.join(", ", names)));
            return;
        }
        String name = me();
        Thread send = new Thread(() -> {
            try {
                CloudApi.sendChat(name, text);
            } catch (CloudApi.CloudException e) {
                system(e.status == 429 ? Lang.tr("Too fast, wait a moment") : Lang.tr("The message was not sent"));
            } catch (Exception e) {
                system(Lang.tr("The message was not sent"));
            }
        }, "Ruhtles IRC send");
        send.setDaemon(true);
        send.start();
    }
}
