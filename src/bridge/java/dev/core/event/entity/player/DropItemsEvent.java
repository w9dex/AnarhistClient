package dev.core.event.entity.player;

import dev.core.event.Cancellable;
import net.minecraft.world.item.ItemStack;

public class DropItemsEvent extends Cancellable {
    private static final DropItemsEvent INSTANCE = new DropItemsEvent();

    public ItemStack itemStack;
    public boolean all;

    public static DropItemsEvent get(ItemStack itemStack, boolean all) {
        INSTANCE.setCancelled(false);
        INSTANCE.itemStack = itemStack;
        INSTANCE.all = all;
        return INSTANCE;
    }
}
