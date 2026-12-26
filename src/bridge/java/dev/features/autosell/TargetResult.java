package dev.features.autosell;

import net.minecraft.world.item.ItemStack;

/** A recognised item and its auction key (Britva AutoSell.TargetResult). */
final class TargetResult {
    final ItemStack itemStack;
    final String itemKey;
    final boolean requiresSearchPagination;

    TargetResult(ItemStack stack, String itemKey, boolean requiresSearchPagination) {
        this.itemStack = stack;
        this.itemKey = itemKey;
        this.requiresSearchPagination = requiresSearchPagination;
    }
}
