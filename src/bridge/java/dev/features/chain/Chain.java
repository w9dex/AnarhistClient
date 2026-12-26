package dev.features.chain;

import dev.ui.kit.Lang;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Chain {
    public String name = "";
    public boolean loop;
    public List<Step> steps = new ArrayList<>();

    public enum Type {
        SMELT("Smelt", "Smelts items in a furnace nearby, or places one from your inventory"),
        CRAFT("Craft", "Crafts an item from the recipe book, at a crafting table when it needs one"),
        MODULE("Module", "Runs any module until you gather an item, or for a time"),
        COMMAND("Command", "Sends a chat command, like /home or /sethome"),
        WAIT("Wait", "Waits a few seconds");

        public final String title;
        public final String hint;

        Type(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    public static final class Step {
        public Type type = Type.SMELT;
        public String text = "";
        public String item = "";
        public int count = 1;
        public int seconds;

        public Step copy() {
            Step s = new Step();
            s.type = type;
            s.text = text;
            s.item = item;
            s.count = count;
            s.seconds = seconds;
            return s;
        }

        public String title() {
            return switch (type) {
                case SMELT -> Lang.tr("Smelt") + " " + (count <= 0 ? Lang.tr("all") : count + " ×") + " " + itemName(item);
                case CRAFT -> Lang.tr("Craft") + " " + count + " × " + itemName(item);
                case MODULE -> (text.isBlank() ? "?" : text) + (item.isBlank() ? seconds > 0 ? " " + seconds + Lang.tr("s") : "" : " → " + count + " × " + itemName(item));
                case COMMAND -> text.isBlank() ? Lang.tr("Command") : (text.startsWith("/") ? text : "/" + text);
                case WAIT -> Lang.tr("Wait") + " " + seconds + Lang.tr("s");
            };
        }
    }

    public static @Nullable Item item(String id) {
        if (id == null || id.isBlank()) return null;
        String clean = id.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        Identifier location = Identifier.tryParse(clean.contains(":") ? clean : "minecraft:" + clean);
        if (location == null) return null;
        Item item = BuiltInRegistries.ITEM.getOptional(location).orElse(null);
        return item == Items.AIR ? null : item;
    }

    public static String itemName(String id) {
        Item item = item(id);
        return item == null ? (id.isBlank() ? "?" : id) : item.getDefaultInstance().getHoverName().getString();
    }

    public static Chain example(String name) {
        Chain chain = new Chain();
        chain.name = name;
        Step smelt = new Step();
        smelt.type = Type.SMELT;
        smelt.item = "raw_iron";
        smelt.count = 3;
        Step craft = new Step();
        craft.type = Type.CRAFT;
        craft.item = "iron_pickaxe";
        craft.count = 1;
        chain.steps.addAll(List.of(smelt, craft));
        return chain;
    }
}
