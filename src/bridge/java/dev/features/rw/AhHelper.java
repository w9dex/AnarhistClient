package dev.features.rw;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.ui.kit.Lang;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AhHelper extends Module {
    private static final Pattern PRICE = Pattern.compile("\\$\\s*(\\d[\\d ,.\\u00A0]*)");
    private static final int LOT_SLOTS = 45;
    private static final int RELIST_SLOT = 52;
    private static final long RELIST_EVERY_MS = 60_100;
    private static final int CHEAP_COLOR = 0x6644E07A;
    private static final int UNIT_COLOR = 0x66FFC23D;
    private static final int BOTH_COLOR = 0x7744D7FF;
    private static boolean tooltipHooked;

    private final KeybindSetting search = add(new KeybindSetting("Search Held Item", "Opens /ah search for the item in your hand", KeybindSetting.NONE));
    private final BooleanSetting cheapest = add(new BooleanSetting("Four Cheapest", "Highlight the four cheapest lots on the page", true));
    private final BooleanSetting perUnit = add(new BooleanSetting("Four Best Per Item", "Highlight the four lots with the lowest price per item", true));
    private final BooleanSetting unitPrice = add(new BooleanSetting("Price Per Item", "Add the price of one item to stacked lots' tooltips", true));
    private final BooleanSetting relist = add(new BooleanSetting("Relist", "In the auction storage, relist expired items about once a minute", false));

    private final Set<Integer> cheapSlots = new HashSet<>();
    private final Set<Integer> unitSlots = new HashSet<>();
    private long lastSearch;
    private long lastRelist = -1;

    public AhHelper() {
        super("AhHelper", "Auction helper for any server: best lots, price per item and relisting", Category.MISC);
        if (!tooltipHooked) {
            tooltipHooked = true;
            ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
                AhHelper self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AhHelper.class);
                if (self != null && self.isEnabled()) self.tooltip(stack, lines);
            });
        }
    }

    private static String title(Screen screen) {
        return screen.getTitle().getString().toLowerCase(Locale.ROOT).replace(' ', ' ');
    }

    private static boolean auction(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?>)) return false;
        String t = title(screen);
        return t.contains("аукцион") || t.contains("auction") || t.contains("поиск") || t.contains("search") || t.contains("маркет")
            || t.contains("market") || t.contains("рынок") || t.contains("/ah") || t.contains("ꈁꀀꈂꌲꈂꀁ") || t.startsWith("☃️ п:") || t.startsWith("0a2z");
    }

    private static boolean storage(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?>)) return false;
        String t = title(screen);
        return t.contains("хранилище") || t.contains("storage");
    }

    static long price(ItemStack stack) {
        long rw = dollarPrice(stack);
        if (rw > 0) return rw;
        double any = dev.features.player.AuctionHelper.lotPrice(stack);
        return any > 0 ? Math.round(any) : -1;
    }

    private static long dollarPrice(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        for (Component line : lore.lines()) {
            String text = ChatFormatting.stripFormatting(line.getString());
            if (text == null || text.contains(Lang.tr("Per item")) || text.contains("Per item")) continue;
            Matcher m = PRICE.matcher(text);
            if (!m.find()) continue;
            String digits = m.group(1).replaceAll("[^0-9]", "");
            if (digits.isEmpty() || digits.length() > 15) continue;
            return Long.parseLong(digits);
        }
        return -1;
    }

    private static boolean sold(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return false;
        for (Component line : lore.lines()) {
            String t = line.getString().toLowerCase(Locale.ROOT);
            if ((t.contains("причин") || t.contains("reason")) && (t.contains("продано") || t.contains("sold"))) return true;
        }
        return false;
    }

    private record Lot(int slot, long total, double unit) {
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        cheapSlots.clear();
        unitSlots.clear();
        if (screen == null || mc.player == null) return;

        if (auction(screen)) {
            AbstractContainerMenu menu = ((AbstractContainerScreen<?>) screen).getMenu();
            int count = Math.min(LOT_SLOTS, menu.slots.size() - 36);
            List<Lot> lots = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ItemStack stack = menu.slots.get(i).getItem();
                if (stack.isEmpty() || sold(stack)) continue;
                long total = price(stack);
                if (total <= 0) continue;
                lots.add(new Lot(i, total, total / (double) Math.max(1, stack.getCount())));
            }
            if (cheapest.isEnabled()) {
                lots.stream().sorted(Comparator.comparingLong(Lot::total)).limit(4).forEach(l -> cheapSlots.add(l.slot));
            }
            if (perUnit.isEnabled()) {
                lots.stream().filter(l -> menu.slots.get(l.slot).getItem().getCount() > 1)
                    .sorted(Comparator.comparingDouble(Lot::unit)).limit(4).forEach(l -> unitSlots.add(l.slot));
            }
        } else if (relist.isEnabled() && storage(screen) && mc.gameMode != null) {
            AbstractContainerMenu menu = ((AbstractContainerScreen<?>) screen).getMenu();
            long now = System.currentTimeMillis();
            if (menu.slots.size() > RELIST_SLOT && menu.getCarried().isEmpty() && (lastRelist < 0 || now - lastRelist >= RELIST_EVERY_MS)) {
                if (menu.slots.get(RELIST_SLOT).hasItem()) {
                    mc.gameMode.handleContainerInput(menu.containerId, RELIST_SLOT, 0, ContainerInput.QUICK_MOVE, mc.player);
                    lastRelist = now;
                }
            }
        }
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action != KeyAction.Press || !search.isBound() || !search.matches(event.key)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.connection == null) return;
        Screen screen = mc.gui.screen();
        if (screen != null && !(screen instanceof AbstractContainerScreen<?>)) return;
        if (System.currentTimeMillis() - lastSearch < 300) return;
        ItemStack held = mc.player.getMainHandItem();
        if (held.isEmpty()) return;
        String name = searchName(held);
        if (name.isBlank()) return;
        mc.player.connection.sendCommand("ah search " + name);
        lastSearch = System.currentTimeMillis();
    }

    private static String searchName(ItemStack stack) {
        String name = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        if (name == null) return "";
        return name.replaceAll("(?i)&[0-9a-fk-or]", "").replace("[★]", "").replaceAll("\\[[^]]*]", "").replaceAll("\\s+", " ").trim();
    }

    /** Overlay colour for a container slot, 0 when the slot is not highlighted. */
    public static int slotColor(Slot slot) {
        AhHelper self = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AhHelper.class);
        if (self == null || !self.isEnabled()) return 0;
        Screen screen = Minecraft.getInstance().gui.screen();
        if (!(screen instanceof AbstractContainerScreen<?> container)) return 0;
        int index = container.getMenu().slots.indexOf(slot);
        boolean cheap = self.cheapSlots.contains(index);
        boolean unit = self.unitSlots.contains(index);
        if (cheap && unit) return BOTH_COLOR;
        if (cheap) return CHEAP_COLOR;
        if (unit) return UNIT_COLOR;
        return 0;
    }

    private void tooltip(ItemStack stack, List<Component> lines) {
        if (!unitPrice.isEnabled() || stack.getCount() <= 1) return;
        Screen screen = Minecraft.getInstance().gui.screen();
        if (screen == null || !auction(screen)) return;
        long total = price(stack);
        if (total <= 0) return;
        lines.add(Component.literal(Lang.tr("Per item") + ": $" + money(total / (double) stack.getCount())).withStyle(ChatFormatting.GREEN));
    }

    private static String money(double value) {
        if (value >= 100) return String.format(Locale.ROOT, "%,.0f", value);
        return String.format(Locale.ROOT, "%.2f", value);
    }

    @Override
    protected void onDisable() {
        cheapSlots.clear();
        unitSlots.clear();
    }
}
