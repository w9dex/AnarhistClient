package dev.features.visuals;

import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.List;
import java.util.Locale;

/** Ported from White: marks PvP items in the inventory and the hotbar. */
public class PvpItemHelper extends Module {
    private final ModeSetting colorMode = add(new ModeSetting("Color Mode", "Own color per item, the theme color, or a fixed color per type", "Custom", List.of("Custom", "Theme", "By Type")));
    private final ModeSetting style = add(new ModeSetting("Style", "How the slot is marked", "Solid", List.of("Solid", "Corners", "Outline", "Fill")));
    private final NumberSetting fillAlpha = add(new NumberSetting("Fill Alpha", "How strong the fill is", 55, 0, 255, 5));
    private final NumberSetting outlineAlpha = add(new NumberSetting("Outline Alpha", "How strong the outline is", 200, 0, 255, 5));
    private final BooleanSetting inInventory = add(new BooleanSetting("In Inventory", "Mark items in inventories and chests", true));
    private final BooleanSetting inHotbar = add(new BooleanSetting("In Hotbar", "Mark items in the hotbar", true));

    private final BooleanSetting apples = add(new BooleanSetting("Apples", "Golden apples", true));
    private final ColorSetting applesColor = add(new ColorSetting("Apples Color", 0xFFFFD700));
    private final ColorSetting gapplesColor = add(new ColorSetting("Enchanted Apples Color", 0xFFFFB300));
    private final BooleanSetting totems = add(new BooleanSetting("Totems", "Totems of undying", true));
    private final ColorSetting totemsColor = add(new ColorSetting("Totems Color", 0xFFFFA502));
    private final BooleanSetting pearls = add(new BooleanSetting("Pearls", "Ender pearls", true));
    private final ColorSetting pearlsColor = add(new ColorSetting("Pearls Color", 0xFF00E5FF));
    private final BooleanSetting chorus = add(new BooleanSetting("Chorus", "Chorus fruit", true));
    private final ColorSetting chorusColor = add(new ColorSetting("Chorus Color", 0xFFD980FA));
    private final BooleanSetting potions = add(new BooleanSetting("Potions", "Potions, healing ones in their own color", true));
    private final ColorSetting healingColor = add(new ColorSetting("Healing Color", 0xFF2ECC71));
    private final ColorSetting potionsColor = add(new ColorSetting("Potions Color", 0xFFFF1493));
    private final BooleanSetting exp = add(new BooleanSetting("Experience", "Bottles of enchanting", true));
    private final ColorSetting expColor = add(new ColorSetting("Experience Color", 0xFF7BED9F));
    private final BooleanSetting webs = add(new BooleanSetting("Cobwebs", "Cobwebs", true));
    private final ColorSetting websColor = add(new ColorSetting("Cobwebs Color", 0xFFF1F2F6));
    private final BooleanSetting serverItems = add(new BooleanSetting("Server Items", "FunTime, HolyWorld and ReallyWorld donate items", true));
    private final ColorSetting serverColor = add(new ColorSetting("Server Items Color", 0xFFFF6B6B));
    private final BooleanSetting other = add(new BooleanSetting("Other PvP", "Crystals, anchors, glowstone, obsidian, mace, bows", false));
    private final ColorSetting otherColor = add(new ColorSetting("Other PvP Color", 0xFFE056FD));

    public PvpItemHelper() {
        super("PvpItemHelper", "Marks PvP items in the inventory and the hotbar", Category.RENDER);
        applesColor.visibleWhen(() -> colorMode.is("Custom") && apples.isEnabled());
        gapplesColor.visibleWhen(() -> colorMode.is("Custom") && apples.isEnabled());
        totemsColor.visibleWhen(() -> colorMode.is("Custom") && totems.isEnabled());
        pearlsColor.visibleWhen(() -> colorMode.is("Custom") && pearls.isEnabled());
        chorusColor.visibleWhen(() -> colorMode.is("Custom") && chorus.isEnabled());
        healingColor.visibleWhen(() -> colorMode.is("Custom") && potions.isEnabled());
        potionsColor.visibleWhen(() -> colorMode.is("Custom") && potions.isEnabled());
        expColor.visibleWhen(() -> colorMode.is("Custom") && exp.isEnabled());
        websColor.visibleWhen(() -> colorMode.is("Custom") && webs.isEnabled());
        serverColor.visibleWhen(() -> colorMode.is("Custom") && serverItems.isEnabled());
        otherColor.visibleWhen(() -> colorMode.is("Custom") && other.isEnabled());
        fillAlpha.visibleWhen(() -> !style.is("Outline"));
        outlineAlpha.visibleWhen(() -> !style.is("Fill"));
    }

    private static PvpItemHelper active() {
        PvpItemHelper self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(PvpItemHelper.class);
        return self != null && self.isEnabled() ? self : null;
    }

    private static boolean apple(Item item) {
        return item == Items.GOLDEN_APPLE || item == Items.ENCHANTED_GOLDEN_APPLE;
    }

    private static boolean potion(ItemStack stack) {
        Item item = stack.getItem();
        return item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION;
    }

    private static String name(ItemStack stack) {
        return stack.getHoverName().getString().toLowerCase(Locale.ROOT);
    }

    private static boolean healing(ItemStack stack) {
        String name = name(stack);
        if (name.contains("исцелен") || name.contains("лечени") || name.contains("святая вода") || name.contains("бож.вода") || name.contains("хилк")
            || name.contains("healing") || name.contains("instant health")) return true;
        if (!potion(stack)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        if (contents.is(Potions.HEALING) || contents.is(Potions.STRONG_HEALING)) return true;
        for (MobEffectInstance effect : contents.getAllEffects()) if (effect.getEffect().equals(MobEffects.INSTANT_HEALTH)) return true;
        return false;
    }

    private static boolean server(ItemStack stack) {
        Item item = stack.getItem();
        if (item == Items.ENDER_EYE || item == Items.SUGAR || item == Items.SNOWBALL || item == Items.DRIED_KELP || item == Items.NETHERITE_SCRAP
            || item == Items.WIND_CHARGE || item == Items.PHANTOM_MEMBRANE || item == Items.FIRE_CHARGE || item == Items.NETHER_STAR
            || item == Items.POPPED_CHORUS_FRUIT || item == Items.PRISMARINE_SHARD || item == Items.HEART_OF_THE_SEA || item == Items.FIREWORK_STAR) return true;
        String name = name(stack);
        return name.contains("святая вода") || name.contains("бож.вода") || name.contains("радиац") || name.contains("радейк") || name.contains("палладин")
            || name.contains("ассасин") || name.contains("снотворн") || name.contains("гнев") || name.contains("ловушк") || name.contains("пульс");
    }

    private static boolean otherPvp(Item item) {
        return item == Items.END_CRYSTAL || item == Items.RESPAWN_ANCHOR || item == Items.GLOWSTONE || item == Items.OBSIDIAN
            || item == Items.MACE || item == Items.CROSSBOW || item == Items.BOW;
    }

    /** The color for the stack, or 0 when it is not a PvP item this module marks. */
    private int color(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Item item = stack.getItem();
        int custom;
        int typed;
        if (potions.isEnabled() && healing(stack)) { custom = healingColor.getColor(); typed = 0xFF2ECC71; }
        else if (apples.isEnabled() && apple(item)) {
            boolean gapple = item == Items.ENCHANTED_GOLDEN_APPLE;
            custom = gapple ? gapplesColor.getColor() : applesColor.getColor();
            typed = gapple ? 0xFFFFB300 : 0xFFFFD700;
        }
        else if (totems.isEnabled() && item == Items.TOTEM_OF_UNDYING) { custom = totemsColor.getColor(); typed = 0xFFFFA502; }
        else if (pearls.isEnabled() && item == Items.ENDER_PEARL) { custom = pearlsColor.getColor(); typed = 0xFF00E5FF; }
        else if (chorus.isEnabled() && (item == Items.CHORUS_FRUIT || item == Items.POPPED_CHORUS_FRUIT)) { custom = chorusColor.getColor(); typed = 0xFFD980FA; }
        else if (exp.isEnabled() && item == Items.EXPERIENCE_BOTTLE) { custom = expColor.getColor(); typed = 0xFF7BED9F; }
        else if (webs.isEnabled() && item == Items.COBWEB) { custom = websColor.getColor(); typed = 0xFFF1F2F6; }
        else if (serverItems.isEnabled() && server(stack)) { custom = serverColor.getColor(); typed = 0xFFFF6B6B; }
        else if (potions.isEnabled() && potion(stack)) { custom = potionsColor.getColor(); typed = 0xFFFF1493; }
        else if (other.isEnabled() && otherPvp(item)) { custom = otherColor.getColor(); typed = 0xFFE056FD; }
        else return 0;
        if (colorMode.is("Theme")) return dev.ui.kit.Theme.accentNow() | 0xFF000000;
        if (colorMode.is("By Type")) return typed;
        return custom | 0xFF000000;
    }

    private void draw(GuiGraphicsExtractor g, int x, int y, int color) {
        int fill = Color.withAlpha(color, fillAlpha.getInt());
        int out = Color.withAlpha(color, outlineAlpha.getInt());
        if (!style.is("Outline") && fillAlpha.getInt() > 0) g.fill(x, y, x + 16, y + 16, fill);
        if (style.is("Fill") || outlineAlpha.getInt() <= 0) return;
        if (style.is("Corners")) {
            g.fill(x, y, x + 4, y + 1, out);
            g.fill(x, y + 1, x + 1, y + 4, out);
            g.fill(x + 12, y, x + 16, y + 1, out);
            g.fill(x + 15, y + 1, x + 16, y + 4, out);
            g.fill(x, y + 15, x + 4, y + 16, out);
            g.fill(x, y + 12, x + 1, y + 15, out);
            g.fill(x + 12, y + 15, x + 16, y + 16, out);
            g.fill(x + 15, y + 12, x + 16, y + 15, out);
        } else {
            g.fill(x, y, x + 16, y + 1, out);
            g.fill(x, y + 15, x + 16, y + 16, out);
            g.fill(x, y + 1, x + 1, y + 15, out);
            g.fill(x + 15, y + 1, x + 16, y + 15, out);
        }
    }

    public static void slot(GuiGraphicsExtractor g, int x, int y, ItemStack stack) {
        PvpItemHelper self = active();
        if (self == null || !self.inInventory.isEnabled()) return;
        int color = self.color(stack);
        if (color != 0) self.draw(g, x, y, color);
    }

    public static void hotbar(GuiGraphicsExtractor g) {
        PvpItemHelper self = active();
        Minecraft mc = Minecraft.getInstance();
        if (self == null || !self.inHotbar.isEnabled() || mc.player == null || mc.gui.hud.isHidden()) return;
        int left = g.guiWidth() / 2 - 90;
        int y = g.guiHeight() - 19;
        for (int i = 0; i < 9; i++) {
            int color = self.color(mc.player.getInventory().getItem(i));
            if (color != 0) self.draw(g, left + i * 20 + 2, y, color);
        }
    }
}
