package dev.features.misc;

import dev.core.event.game.ReceiveMessageEvent;
import dev.ui.kit.Lang;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.game.ChatUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChatTranslator extends Module {
    private static final String ARROW = "↳ ";
    private static final Pattern PLAYER_CHAT = Pattern.compile("^(?:\\[[^\\]]{0,24}\\]\\s*|\\S{1,12}\\s+)?<?([A-Za-z0-9_]{3,16})>?\\s*(?::|»|>|->|\\|)\\s+(.+)$");
    private static final Pattern ANGLE_CHAT = Pattern.compile("<([A-Za-z0-9_]{3,16})>\\s*(.+)$");

    private final ModeSetting language = add(new ModeSetting("Language", "Language to translate messages into, Auto follows the interface",
        "Auto", List.of("Auto", "English", "Russian", "Ukrainian", "German", "Spanish")));
    private final BooleanSetting onlyPlayers = add(new BooleanSetting("Only players", "Translate only messages that look like player chat", true));
    private final BooleanSetting own = add(new BooleanSetting("Own messages", "Also translate what you write yourself, handy to try it out alone", false));

    public ChatTranslator() {
        super("Chat Translator", "Translates chat messages into your language", Category.MISC);
    }

    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        if (event.message == null) return;
        String raw = ChatFormatting.stripFormatting(event.message.getString());
        if (raw == null) return;
        raw = raw.strip();
        if (raw.startsWith(ARROW.strip()) || raw.startsWith(ChatUtil.prefix().getString().strip())) return;

        String body = raw;
        String name = null;
        Matcher angle = ANGLE_CHAT.matcher(raw);
        Matcher chat = PLAYER_CHAT.matcher(raw);
        if (angle.find()) {
            name = angle.group(1);
            body = angle.group(2);
        } else if (chat.matches()) {
            name = chat.group(1);
            body = chat.group(2);
        } else if (onlyPlayers.isEnabled()) {
            return;
        }
        body = body.strip();
        if (body.length() < 3 || !hasLetters(body)) return;
        Minecraft mc = Minecraft.getInstance();
        if (!own.isEnabled() && name != null && mc.player != null && name.equalsIgnoreCase(mc.player.getGameProfile().name())) return;

        String target = targetCode();
        if (target.equals("ru") && mostlyCyrillic(body)) return;
        String who = name;
        Lang.translateAsync(body, target, translated -> mc.execute(() -> {
            if (!isEnabled() || mc.player == null) return;
            String line = who == null ? translated : who + ": " + translated;
            ChatUtil.send(Component.literal(ARROW).withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(line).withStyle(ChatFormatting.GRAY)));
        }));
    }

    private String targetCode() {
        return switch (language.get()) {
            case "English" -> "en";
            case "Russian" -> "ru";
            case "Ukrainian" -> "uk";
            case "German" -> "de";
            case "Spanish" -> "es";
            default -> Lang.russian() ? "ru" : "en";
        };
    }

    private static boolean hasLetters(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetter(text.charAt(i))) return true;
        }
        return false;
    }

    private static boolean mostlyCyrillic(String text) {
        int letters = 0, cyrillic = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isLetter(c)) continue;
            letters++;
            if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CYRILLIC) cyrillic++;
        }
        return letters > 0 && cyrillic * 2 > letters;
    }
}
