package dev.game.inventory;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

public final class PlayerInv {
    private PlayerInv() {
    }

    public static Inventory inventory() {
        return Minecraft.getInstance().player.getInventory();
    }

    public static ItemStack get(int index) {
        return inventory().getItem(index);
    }

    public static int findHotbar(Predicate<ItemStack> filter) {
        Inventory inventory = inventory();
        if (filter.test(inventory.getSelectedItem())) return inventory.getSelectedSlot();
        for (int i = 0; i < 9; i++) {
            if (filter.test(inventory.getItem(i))) return i;
        }
        return -1;
    }

    public static int find(Predicate<ItemStack> filter) {
        int hotbar = findHotbar(filter);
        if (hotbar >= 0) return hotbar;
        Inventory inventory = inventory();
        for (int i = 9; i < 36; i++) {
            if (filter.test(inventory.getItem(i))) return i;
        }
        return -1;
    }

    public static int emptyHotbar() {
        for (int i = 0; i < 9; i++) {
            if (get(i).isEmpty()) return i;
        }
        return -1;
    }

    public static void select(int hotbar) {
        if (hotbar >= 0 && hotbar < 9) inventory().setSelectedSlot(hotbar);
    }
}
