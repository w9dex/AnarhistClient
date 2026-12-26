package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.InventoryActions;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

public class AutoArmor extends Module {
    private static final EquipmentSlot[] SLOTS = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };

    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between two pieces", 3, 0, 20, 1));
    private final BooleanSetting keepElytra = add(new BooleanSetting("Keep Elytra", "Never take off elytra for a chestplate", true));

    private int wait;

    public AutoArmor() {
        super("AutoArmor", "Puts on the best armor from the inventory", Category.PLAYER);
    }

    private static EquipmentSlot slotOf(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable == null ? null : equippable.slot();
    }

    private static double score(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        double armor = 0;
        double toughness = 0;
        for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (entry.attribute().equals(Attributes.ARMOR)) armor += entry.modifier().amount();
            if (entry.attribute().equals(Attributes.ARMOR_TOUGHNESS)) toughness += entry.modifier().amount();
        }
        double durability = stack.isDamageableItem() ? 1 - (double) stack.getDamageValue() / Math.max(1, stack.getMaxDamage()) : 1;
        return armor + toughness * 0.6 + durability * 0.2;
    }

    private static int armorMenuSlot(EquipmentSlot slot) {
        return InventoryMenu.ARMOR_SLOT_START + switch (slot) {
            case HEAD -> 0;
            case CHEST -> 1;
            case LEGS -> 2;
            default -> 3;
        };
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || InventoryActions.get().busy() || !InventoryActions.canClick()) return;
        if (wait-- > 0) return;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack worn = mc.player.getItemBySlot(slot);
            if (keepElytra.isEnabled() && worn.is(Items.ELYTRA)) continue;
            double wornScore = score(worn);
            int best = -1;
            double bestScore = wornScore + 0.5;
            for (int i = 0; i < 36; i++) {
                ItemStack stack = PlayerInv.get(i);
                if (slotOf(stack) != slot) continue;
                double s = score(stack);
                if (s > bestScore) {
                    bestScore = s;
                    best = i;
                }
            }
            if (best < 0) continue;
            int from = InventoryActions.menuSlot(best);
            int to = armorMenuSlot(slot);
            if (worn.isEmpty()) {
                InventoryActions.get().enqueue(InventoryActions.Click.quickMove(from));
            } else {
                InventoryActions.get().enqueue(InventoryActions.Click.pickup(from), InventoryActions.Click.pickup(to), InventoryActions.Click.pickup(from));
            }
            wait = delay.getInt();
            return;
        }
    }
}
