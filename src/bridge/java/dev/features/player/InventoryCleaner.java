package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.InventoryActions;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class InventoryCleaner extends Module {
    private static final Map<String, Set<Item>> GROUPS = Map.of(
        "Rotten Flesh", Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.POISONOUS_POTATO),
        "Seeds", Set.of(Items.WHEAT_SEEDS, Items.BEETROOT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS),
        "Dirt", Set.of(Items.DIRT, Items.COARSE_DIRT, Items.GRAVEL, Items.SAND, Items.NETHERRACK, Items.TUFF, Items.DIORITE, Items.GRANITE, Items.ANDESITE),
        "Mob Drops", Set.of(Items.BONE, Items.STRING, Items.FEATHER, Items.GUNPOWDER, Items.LEATHER, Items.INK_SAC),
        "Flowers", Set.of(Items.DANDELION, Items.POPPY, Items.SHORT_GRASS, Items.FERN, Items.DEAD_BUSH, Items.KELP, Items.SEAGRASS),
        "Arrows", Set.of(Items.ARROW, Items.TIPPED_ARROW, Items.SPECTRAL_ARROW)
    );

    private final MultiModeSetting junk = add(new MultiModeSetting("Junk", "What gets thrown away",
        List.of("Rotten Flesh", "Seeds", "Dirt", "Mob Drops", "Flowers", "Arrows"), "Rotten Flesh", "Seeds", "Flowers"));
    private final MultiModeSetting where = add(new MultiModeSetting("Where", "Which part of the inventory is cleaned", List.of("Inventory", "Hotbar"), "Inventory"));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between two stacks", 3, 0, 20, 1));

    private int wait;

    public InventoryCleaner() {
        super("InventoryCleaner", "Throws junk out of the inventory", Category.MISC);
    }

    public boolean isJunk(ItemStack stack) {
        if (stack.isEmpty()) return false;
        for (Map.Entry<String, Set<Item>> group : GROUPS.entrySet()) {
            if (junk.isEnabled(group.getKey()) && group.getValue().contains(stack.getItem())) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || InventoryActions.get().busy() || !InventoryActions.canClick()) return;
        if (wait-- > 0) return;
        int from = where.isEnabled("Hotbar") ? 0 : 9;
        int to = where.isEnabled("Inventory") ? 36 : 9;
        for (int i = from; i < to; i++) {
            if (!isJunk(PlayerInv.get(i))) continue;
            InventoryActions.get().enqueue(InventoryActions.Click.throwStack(InventoryActions.menuSlot(i)));
            wait = delay.getInt();
            return;
        }
    }
}
