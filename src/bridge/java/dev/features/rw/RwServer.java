package dev.features.rw;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public final class RwServer {
    private static final String[] HOSTS = {"reallyworld.ru", "reallyworld.me", "playrw.ru", "playrw.me"};

    public enum Activation { USE, SNEAK_OFFHAND }

    public enum Gadget {
        TRAP("Trap", "ловушка", Items.HEART_OF_THE_SEA, Activation.USE, false),
        ENDER_TRAP("Ender Trap", "эндер ловушка", Items.HEART_OF_THE_SEA, Activation.USE, false),
        STONE_TRAP("Stone Trap", "каменная ловушка", Items.FIREWORK_STAR, Activation.USE, true),
        HELL_TRAP("Hell Trap", "адская ловушка", Items.NETHERITE_SCRAP, Activation.USE, true),
        ANTI_FLY("Anti Fly", "анти полет", Items.FIREWORK_STAR, Activation.SNEAK_OFFHAND, false),
        DARK_PULSE("Dark Pulse", "темный пульс", Items.FIREWORK_STAR, Activation.SNEAK_OFFHAND, false);

        public final String label;
        final String marker;
        public final Item item;
        public final Activation activation;
        final boolean loose;

        Gadget(String label, String marker, Item item, Activation activation, boolean loose) {
            this.label = label;
            this.marker = marker;
            this.item = item;
            this.activation = activation;
            this.loose = loose;
        }

        public boolean trap() {
            return activation == Activation.USE;
        }

        public boolean matches(ItemStack stack) {
            if (stack == null || stack.isEmpty() || !stack.is(item)) return false;
            String name = plain(stack.getHoverName().getString());
            return loose ? name.contains(marker) : name.equals(marker);
        }
    }

    private RwServer() {
    }

    public static String plain(@Nullable String text) {
        if (text == null) return "";
        String stripped = ChatFormatting.stripFormatting(text);
        if (stripped == null) return "";
        return stripped.toLowerCase(Locale.ROOT).replace('ё', 'е').replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }

    public static @Nullable Gadget identify(ItemStack stack) {
        for (Gadget gadget : Gadget.values()) {
            if (gadget.matches(stack)) return gadget;
        }
        return null;
    }

    public static boolean isHost(@Nullable String address) {
        if (address == null) return false;
        String host = address.toLowerCase(Locale.ROOT).strip();
        int colon = host.lastIndexOf(':');
        if (colon > 0 && host.indexOf(':') == colon) host = host.substring(0, colon);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        for (String known : HOSTS) {
            if (host.equals(known) || host.endsWith("." + known)) return true;
        }
        return host.contains("reallyworld");
    }

    public static boolean connected() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && isHost(server.ip);
    }
}
