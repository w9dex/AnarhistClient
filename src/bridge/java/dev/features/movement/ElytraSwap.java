package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.InventoryActions;
import dev.game.entity.MoveInput;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

public class ElytraSwap extends Module {
    private static final int CHEST = InventoryMenu.ARMOR_SLOT_START + 1;

    private final BooleanSetting deploy = add(new BooleanSetting("Deploy", "Open the elytra right away when swapped on in the air", true));

    private boolean swapping;
    private boolean toElytra;
    private int deployIn;

    public ElytraSwap() {
        super("ElytraSwap", "Swaps between elytra and chestplate on a key", Category.MOVEMENT);
    }

    @Override
    public boolean savesEnabledState() {
        return false;
    }

    private static double chestScore(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.slot() != EquipmentSlot.CHEST || stack.is(Items.ELYTRA)) return -1;
        double score = 0;
        for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (entry.attribute().equals(Attributes.ARMOR)) score += entry.modifier().amount();
            if (entry.attribute().equals(Attributes.ARMOR_TOUGHNESS)) score += entry.modifier().amount() * 0.6;
        }
        return score;
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        swapping = false;
        deployIn = -1;
        if (player == null || InventoryActions.get().busy() || !InventoryActions.canClick()) {
            setEnabled(false);
            return;
        }
        toElytra = !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
        int found = -1;
        if (toElytra) {
            int best = Integer.MAX_VALUE;
            for (int i = 0; i < 36; i++) {
                ItemStack stack = PlayerInv.get(i);
                if (stack.is(Items.ELYTRA) && stack.getMaxDamage() - stack.getDamageValue() > 1 && stack.getDamageValue() < best) {
                    best = stack.getDamageValue();
                    found = i;
                }
            }
        } else {
            double best = -1;
            for (int i = 0; i < 36; i++) {
                double score = chestScore(PlayerInv.get(i));
                if (score > best) {
                    best = score;
                    found = i;
                }
            }
        }
        if (found < 0) {
            setEnabled(false);
            return;
        }
        int from = InventoryActions.menuSlot(found);
        if (player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
            InventoryActions.get().enqueue(InventoryActions.Click.quickMove(from));
        } else {
            InventoryActions.get().enqueue(InventoryActions.Click.pickup(from), InventoryActions.Click.pickup(CHEST), InventoryActions.Click.pickup(from));
        }
        swapping = true;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            setEnabled(false);
            return;
        }
        if (swapping) {
            if (InventoryActions.get().busy()) return;
            swapping = false;
            boolean falling = !player.onGround() && player.getDeltaMovement().y < 0 && !player.isInWater();
            if (toElytra && deploy.isEnabled() && falling && player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                deployIn = 1;
                return;
            }
            setEnabled(false);
            return;
        }
        if (deployIn > 0) {
            deployIn--;
            MoveInput.releaseAll();
            return;
        }
        if (deployIn == 0) {
            MoveInput.holdJump();
            deployIn = -1;
            return;
        }
        setEnabled(false);
    }
}
