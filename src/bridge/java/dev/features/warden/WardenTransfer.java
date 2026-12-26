package dev.features.warden;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

final class WardenTransfer {
    // Only deposit a slot whose whole stack came from our own quick-moves.
    private final Map<Integer, ItemStack> acquired = new HashMap<>();
    private int cursor;
    int moved;

    void opened() { cursor = 0; }

    boolean carrying(Minecraft mc) {
        acquired.entrySet().removeIf(entry -> !ItemStack.matches(entry.getValue(), mc.player.getInventory().getItem(entry.getKey())));
        return !acquired.isEmpty();
    }

    boolean step(Minecraft mc, ChestMenu menu, boolean deposit, String filter) {
        int chestSlots = menu.slots.size() - 36;
        while (cursor < (deposit ? 36 : chestSlots)) {
            int slot = (deposit ? chestSlots : 0) + cursor++;
            var stack = menu.getSlot(slot).getItem();
            if (stack.isEmpty()) continue;
            if (deposit) {
                int inventorySlot = menu.getSlot(slot).getContainerSlot();
                var recorded = acquired.get(inventorySlot);
                if (recorded == null || !ItemStack.matches(recorded, stack)) continue;
                click(mc, menu, slot);
                var remaining = menu.getSlot(slot).getItem();
                if (remaining.isEmpty()) acquired.remove(inventorySlot);
                else acquired.put(inventorySlot, remaining.copy());
            } else {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                if (!filter.isBlank() && Arrays.stream(filter.split("[, ]+")).noneMatch(token ->
                    id.equals(token.contains(":") ? token : "minecraft:" + token))) continue;
                var inventory = mc.player.getInventory();
                boolean[] eligible = new boolean[36];
                for (int i = 0; i < 36; i++) {
                    var before = inventory.getItem(i);
                    eligible[i] = before.isEmpty() || acquired.containsKey(i) && ItemStack.matches(before, acquired.get(i));
                }
                var taken = stack.copy();
                click(mc, menu, slot);
                moved += Math.max(0, taken.getCount() - menu.getSlot(slot).getItem().getCount());
                for (int i = 0; i < 36; i++) {
                    var after = inventory.getItem(i);
                    if (eligible[i] && ItemStack.isSameItemSameComponents(after, taken)) acquired.put(i, after.copy());
                }
            }
            return true;
        }
        return false;
    }

    private void click(Minecraft mc, ChestMenu menu, int slot) {
        mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE, mc.player);
    }
}
