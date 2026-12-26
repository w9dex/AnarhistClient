package dev.game;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class ChatUtil {
    private ChatUtil() {
    }

    public static MutableComponent prefix(String name) {
        MutableComponent prefix = Component.empty();
        for (int i = 0; i < name.length(); i++) {
            int rgb = flowing(i);
            prefix.append(Component.literal(String.valueOf(name.charAt(i))).withStyle(style -> style.withColor(rgb).withBold(true)));
        }
        return prefix.append(Component.literal(" » ").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static final int FLOW_MARK = 0xFE0100;

    public static int flowing(int index) {
        return FLOW_MARK | (index & 0xFF);
    }

    public static int flowIndex(int rgb) {
        return (rgb & 0xFFFF00) == FLOW_MARK ? rgb & 0xFF : -1;
    }

    /**
     * True when {@code message} is one of our own client chat lines. Every client message is sent through
     * {@link #prefix(String)}, whose gradient prefix characters carry the distinctive {@link #FLOW_MARK} colour tag; we
     * look for that colour anywhere in the component tree, so detection is exact (no brittle text matching) and server
     * or player messages (which never use this colour) are left alone.
     */
    public static boolean isClientMessage(Component message) {
        if (message == null) return false;
        net.minecraft.network.chat.Style style = message.getStyle();
        if (style != null) {
            net.minecraft.network.chat.TextColor color = style.getColor();
            if (color != null && flowIndex(color.getValue()) >= 0) return true;
        }
        for (Component sibling : message.getSiblings()) {
            if (isClientMessage(sibling)) return true;
        }
        return false;
    }

    public static MutableComponent prefix() {
        return prefix("ruhtles");
    }

    public static void info(String message) {
        send(prefix().append(Component.literal(message).withStyle(ChatFormatting.GRAY)));
    }

    public static void success(String message) {
        send(prefix().append(Component.literal(message).withStyle(ChatFormatting.GREEN)));
    }

    public static void warn(String message) {
        send(prefix().append(Component.literal(message).withStyle(ChatFormatting.YELLOW)));
    }

    public static void error(String message) {
        send(prefix().append(Component.literal(message).withStyle(ChatFormatting.RED)));
    }

    public static void line(String text, String note) {
        send(Component.literal(text).withStyle(ChatFormatting.WHITE).append(Component.literal(note).withStyle(ChatFormatting.GRAY)));
    }

    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    public static String smallCaps(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (char c : text.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            out.append(c >= 'a' && c <= 'z' ? SMALL.charAt(c - 'a') : c);
        }
        return out.toString();
    }

    public static void send(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(message);
    }
}
