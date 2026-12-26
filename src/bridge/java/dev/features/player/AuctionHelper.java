package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AuctionHelper extends Module {
    private static final int MAX_SAMPLES = 60;
    private static final Pattern NUMBER = Pattern.compile("(\\d{1,3}(?:[ ,.\\u00A0\\u202F]\\d{3})+|\\d+(?:[.,]\\d+)?)\\s*(кк|kk|млн|тыс|к|k|м|m)?", Pattern.CASE_INSENSITIVE);
    private static final String[] PRICE_WORDS = {"цен", "стоим", "price", "$", "монет", "coins", "⛃", "¤"};

    private final NumberSetting deal = add(new NumberSetting("Deal", "How much below the usual price counts as a deal, percent", 25, 5, 80, 5));
    private final BooleanSetting showExpensive = add(new BooleanSetting("Expensive", "Overpriced lots glow red", true));
    private final NumberSetting minSamples = add(new NumberSetting("Min Samples", "How many lots of an item it must have seen before judging it", 3, 2, 20, 1));

    private final Map<String, ArrayDeque<Double>> prices = new HashMap<>();
    private final Set<String> seen = new HashSet<>();
    private static boolean tooltipRegistered;

    public AuctionHelper() {
        super("AuctionHelper", "Learns auction prices and marks the deals", Category.MISC);
        if (!tooltipRegistered) {
            tooltipRegistered = true;
            ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
                AuctionHelper self = (dev.boot.Ruhtles.MODULES == null ? null : dev.boot.Ruhtles.MODULES.get(AuctionHelper.class));
                if (self != null && self.isEnabled()) self.tooltip(stack, lines);
            });
        }
    }

    private static boolean auctionOpen() {
        Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?>)) return false;
        String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        return title.contains("аукцион") || title.contains("auction") || title.contains("рынок") || title.contains("market") || title.contains("/ah");
    }

    private static String key(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        return name == null ? id : id + "|" + ChatFormatting.stripFormatting(name.getString());
    }

    public static double lotPrice(ItemStack stack) {
        return price(stack);
    }

    static double price(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        for (Component line : lore.lines()) {
            String text = ChatFormatting.stripFormatting(line.getString());
            if (text == null) continue;
            String lower = text.toLowerCase(Locale.ROOT);
            boolean priceLine = false;
            for (String word : PRICE_WORDS) {
                if (lower.contains(word)) {
                    priceLine = true;
                    break;
                }
            }
            if (!priceLine) continue;
            Matcher m = NUMBER.matcher(lower);
            if (!m.find()) continue;
            return parse(m.group(1), m.group(2));
        }
        return -1;
    }

    private static double parse(String number, @Nullable String suffix) {
        String n = number.replace(' ', ' ').replace(' ', ' ');
        double value;
        if (n.matches("\\d{1,3}([ ,.]\\d{3})+")) {
            value = Double.parseDouble(n.replaceAll("[ ,.]", ""));
        } else {
            value = Double.parseDouble(n.replace(',', '.'));
        }
        if (suffix != null) {
            switch (suffix.toLowerCase(Locale.ROOT)) {
                case "к", "k", "тыс" -> value *= 1_000;
                case "кк", "kk", "м", "m", "млн" -> value *= 1_000_000;
                default -> {
                }
            }
        }
        return value;
    }

    private static double unitPrice(ItemStack stack) {
        double price = price(stack);
        return price <= 0 ? -1 : price / Math.max(1, stack.getCount());
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!auctionOpen()) return;
        AbstractContainerMenu menu = ((AbstractContainerScreen<?>) Minecraft.getInstance().gui.screen()).getMenu();
        int lots = menu.slots.size() - 36;
        for (int i = 0; i < lots; i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            if (stack.isEmpty()) continue;
            double unit = unitPrice(stack);
            if (unit <= 0) continue;
            ItemLore lore = stack.get(DataComponents.LORE);
            String signature = key(stack) + "#" + stack.getCount() + "#" + (lore == null ? "" : lore.lines().toString().hashCode());
            if (!seen.add(signature)) continue;
            ArrayDeque<Double> list = prices.computeIfAbsent(key(stack), k -> new ArrayDeque<>());
            double usual = median(list);
            if (list.size() >= 5 && (unit > usual * 20 || unit < usual / 20)) continue;
            list.addLast(unit);
            while (list.size() > MAX_SAMPLES) list.pollFirst();
        }
        if (seen.size() > 20_000) seen.clear();
    }

    private double usual(ItemStack stack) {
        ArrayDeque<Double> list = prices.get(key(stack));
        if (list == null || list.size() < minSamples.getInt()) return -1;
        return median(list);
    }

    private static double median(ArrayDeque<Double> list) {
        if (list.isEmpty()) return -1;
        List<Double> sorted = new ArrayList<>(list);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    public static int slotColor(Slot slot) {
        AuctionHelper self = (dev.boot.Ruhtles.MODULES == null ? null : dev.boot.Ruhtles.MODULES.get(AuctionHelper.class));
        if (self == null || !self.isEnabled() || !auctionOpen()) return 0;
        if (slot.container == Minecraft.getInstance().player.getInventory()) return 0;
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return 0;
        double unit = unitPrice(stack);
        double usual = self.usual(stack);
        if (unit <= 0 || usual <= 0) return 0;
        if (unit <= usual * (1 - self.deal.get() / 100)) return 0x7044E07A;
        if (self.showExpensive.isEnabled() && unit >= usual * (1 + self.deal.get() / 100)) return 0x60FF4A55;
        return 0;
    }

    private void tooltip(ItemStack stack, List<Component> lines) {
        if (!auctionOpen()) return;
        double unit = unitPrice(stack);
        double usual = usual(stack);
        if (unit <= 0) return;
        ArrayDeque<Double> list = prices.get(key(stack));
        int samples = list == null ? 0 : list.size();
        lines.add(Component.empty());
        lines.add(Component.literal("За штуку: " + money(unit)).withStyle(ChatFormatting.GRAY));
        if (usual <= 0) {
            lines.add(Component.literal("Обычная цена: мало данных (" + samples + "/" + minSamples.getInt() + ")").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        double diff = (usual - unit) / usual * 100;
        double profit = (usual - unit) * stack.getCount();
        lines.add(Component.literal("Обычная цена: " + money(usual) + " (" + samples + " лотов)").withStyle(ChatFormatting.GRAY));
        if (profit > 0) {
            lines.add(Component.literal("Выгода: +" + money(profit) + String.format(Locale.ROOT, " (%.0f%% дешевле)", diff)).withStyle(ChatFormatting.GREEN));
        } else {
            lines.add(Component.literal(String.format(Locale.ROOT, "Дороже обычного на %.0f%%", -diff)).withStyle(ChatFormatting.RED));
        }
    }

    private static String money(double value) {
        if (value >= 1_000_000) return String.format(Locale.ROOT, "%.2fкк", value / 1_000_000);
        if (value >= 10_000) return String.format(Locale.ROOT, "%.1fк", value / 1_000);
        if (value >= 100) return String.format(Locale.ROOT, "%.0f", value);
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
