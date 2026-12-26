package dev.features.autosell;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Item checks and auction price parsing taken from Britva (AuctionPurchaseRules, BritvaClient, AucHelper). */
final class Rules {
    private Rules() {}

    private static final Set<String> CRUSHER_SWORD_LORE_LINES = Set.of("Опытный III", "Вампиризм II", "Окисление II", "Яд III", "Детекция III");
    private static final Pattern BUY_MARKER = Pattern.compile("literal\\{\\s*➥\\s*Нажмите\\s*\\}.*?literal\\{\\s*купить\\s*\\}", Pattern.DOTALL);
    private static final Pattern PRICE = Pattern.compile("Цен[аa]:\\s*\\}\\[style=\\{color=#FFFFE6[^\\]]*?siblings=\\[literal\\{\\s*\\$?\\s*([\\d,]+)\\s*\\}\\[style=\\{color=#00FF00", Pattern.DOTALL);

    static String componentsText(ItemStack stack) {
        DataComponentMap components = stack.getComponents();
        return components != null ? components.toString() : null;
    }

    /** Britva parseAuctionPrice: Long.MAX_VALUE when the price is not found. */
    static long parseAuctionPrice(String text) {
        if (text == null) return Long.MAX_VALUE;
        Matcher marker = BUY_MARKER.matcher(text);
        if (!marker.find()) return Long.MAX_VALUE;
        Matcher price = PRICE.matcher(text.substring(marker.end()));
        if (!price.find()) return Long.MAX_VALUE;
        String digits = price.group(1).replace(",", "");
        if (digits.isEmpty()) return Long.MAX_VALUE;
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    static int enchantmentLevel(ItemStack stack, ResourceKey<Enchantment> key) {
        Minecraft mc = Minecraft.getInstance();
        if (stack == null || mc.level == null) return 0;
        ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
        if (enchantments == null) return 0;
        return enchantments.getLevel(mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key));
    }

    static boolean hasLoreText(ItemStack stack, String text) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return false;
        for (Component line : lore.lines()) if (line.getString().contains(text)) return true;
        return false;
    }

    static boolean hasCachedLoreText(ItemStack stack, String text) {
        return hasLoreText(stack, text);
    }

    static boolean hasCrusherSwordLore(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return false;
        int matched = 0;
        for (Component line : lore.lines()) {
            if (CRUSHER_SWORD_LORE_LINES.contains(line.getString()) && ++matched == CRUSHER_SWORD_LORE_LINES.size()) return true;
        }
        return false;
    }

    // --- AucHelper.auctionSearchAlias ---

    private static String sanitizeSearchName(String name) {
        return name.replaceAll("[^a-zA-Zа-яА-ЯёЁ0-9 ]", "").replaceAll("\\s+", " ").trim();
    }

    private static String sanitizeRussianName(String name) {
        return name.replaceAll("[^а-яА-ЯёЁ ]", "").replaceAll("\\s+", " ").trim();
    }

    private static String funTimeItemId(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        CompoundTag tag = data.copyTag();
        String id = tag.getCompoundOrEmpty("PublicBukkitValues").getStringOr("minecraft:ftid", "");
        return id.isEmpty() ? null : id;
    }

    private static String firstPotionEffectName(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return null;
        Iterator<MobEffectInstance> effects = contents.getAllEffects().iterator();
        if (!effects.hasNext()) return null;
        String name = sanitizeRussianName(effects.next().getEffect().value().getDisplayName().getString());
        return name.isEmpty() ? null : name;
    }

    static String auctionSearchAlias(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        String id = funTimeItemId(stack);
        if (id != null) {
            String alias = AuctionItemAliasRegistry.CUSTOM_ITEM_NAMES.get(id);
            if (alias != null) return alias;
        }
        String display = sanitizeSearchName(stack.getHoverName().getString());
        String displayAlias = AuctionItemAliasRegistry.DISPLAY_NAME_ALIASES.get(display.toLowerCase());
        if (displayAlias != null) return displayAlias;
        String lower = stack.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        if (stack.getItem() == net.minecraft.world.item.Items.TNT && lower.contains("tier")) {
            if (lower.contains("black")) return "Таер блэк";
            if (lower.contains("white")) return "Таер вайт";
        }
        String potion = firstPotionEffectName(stack);
        if (potion != null) return potion;
        if (stack.get(DataComponents.CUSTOM_NAME) != null) return null;
        return AuctionItemAliasRegistry.VANILLA_ITEM_NAMES.get(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
    }

    static final List<String> SCOPES = List.of("Hand", "Hotbar", "Inventory");

    /** AutoSellScope.allows: slot bounds for one run; excludes armour and offhand. */
    static boolean allows(String scope, int handSlot, int slot) {
        if (slot < 0 || slot >= 36) return false;
        return switch (scope) {
            case "Hand" -> handSlot >= 0 && handSlot < 9 && slot == handSlot;
            case "Hotbar" -> slot < 9;
            case "Inventory" -> true;
            default -> false;
        };
    }
}
