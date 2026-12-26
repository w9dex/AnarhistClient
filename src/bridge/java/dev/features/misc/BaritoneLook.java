package dev.features.misc;

import dev.game.ChatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Baritone in the client's own look: its chat lines get the gradient "baritone »" prefix. Hiding it from Mod Menu lives in {@link dev.core.hide.Stealth}. */
public final class BaritoneLook {
    private BaritoneLook() {
    }

    public static void install() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
        } catch (Throwable missing) {
            return;
        }
        try {
            baritone.api.BaritoneAPI.getSettings().logger.value = BaritoneLook::log;
        } catch (Throwable ignored) {
        }
    }

    private static void log(Component message) {
        if (!dev.core.hide.Hooks.active) return;
        MutableComponent body = Component.empty();
        boolean skipping = true;
        for (Component part : message.getSiblings()) {
            String text = part.getString();
            if (skipping && (text.isBlank() || text.contains("Baritone]") || text.equals("[B]"))) continue;
            skipping = false;
            body.append(part);
        }
        if (skipping && message.getSiblings().isEmpty()) body.append(message);
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> ChatUtil.send(ChatUtil.prefix("baritone").append(body)));
    }
}
