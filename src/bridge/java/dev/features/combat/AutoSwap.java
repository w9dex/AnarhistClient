package dev.features.combat;

import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.MouseButtonEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.InventoryActions;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

public class AutoSwap extends Module {
    private static final List<String> ITEMS = List.of("Ball", "Golden Apple", "Shield", "Totem");

    private final ModeSetting first = add(new ModeSetting("First Item", "What the first press puts in the offhand", "Totem", ITEMS));
    private final ModeSetting second = add(new ModeSetting("Second Item", "What the next press puts in the offhand", "Ball", ITEMS));
    private final KeybindSetting key = add(new KeybindSetting("Swap Key", "Swaps the offhand to the other item", KeybindSetting.NONE));
    private final BooleanSetting notify = add(new BooleanSetting("Notifications", "A notification with the item after every swap", true));
    private final BooleanSetting onlyEnchanted = add(new BooleanSetting("Only Enchanted Totem", "Takes only a totem with the glint", false));

    private boolean toSecond;

    public AutoSwap() {
        super("AutoSwap", "Swaps the offhand between two items with one key", Category.COMBAT);
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Press && key.matches(event.key)) swap();
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (event.action == KeyAction.Press && key.matches(KeybindSetting.mouse(event.button))) swap();
    }

    private void swap() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || InventoryActions.get().busy() || !InventoryActions.canClick()) return;
        String wanted = toSecond ? second.get() : first.get();
        int slot = find(wanted);
        if (slot < 0) {
            if (notify.isEnabled()) dev.features.visuals.screen.Notifications.show("AutoSwap", "No " + wanted.toLowerCase(java.util.Locale.ROOT) + " in the inventory", true);
            return;
        }
        ItemStack stack = PlayerInv.inventory().getItem(slot).copy();
        InventoryActions.get().enqueue(true, InventoryActions.Click.swap(InventoryActions.menuSlot(slot), Inventory.SLOT_OFFHAND));
        toSecond = !toSecond;
        if (notify.isEnabled()) dev.features.visuals.screen.Notifications.show("AutoSwap", "Swapped to " + stack.getHoverName().getString(), false);
    }

    private int find(String wanted) {
        Item item = switch (wanted) {
            case "Ball" -> Items.PLAYER_HEAD;
            case "Golden Apple" -> Items.GOLDEN_APPLE;
            case "Shield" -> Items.SHIELD;
            default -> Items.TOTEM_OF_UNDYING;
        };
        if (item == Items.TOTEM_OF_UNDYING) {
            int glint = PlayerInv.find(stack -> stack.is(Items.TOTEM_OF_UNDYING) && stack.hasFoil());
            if (glint >= 0 || onlyEnchanted.isEnabled()) return glint;
        }
        return PlayerInv.find(stack -> stack.is(item));
    }
}
