package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class AutoEat extends Module {
    private final NumberSetting hunger = add(new NumberSetting("Hunger", "Eat when the food bar is at or below this", 14, 1, 19, 1));
    private final BooleanSetting gapples = add(new BooleanSetting("Golden Apples", "Golden apples count as food too", false));

    private int previous = -1;
    private boolean eating;

    public AutoEat() {
        super("AutoEat", "Eats when the food bar gets low", Category.MISC);
    }

    @Override
    protected void onDisable() {
        stop();
    }

    private boolean edible(ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null) return false;
        if (stack.is(Items.ROTTEN_FLESH) || stack.is(Items.SPIDER_EYE) || stack.is(Items.POISONOUS_POTATO) || stack.is(Items.PUFFERFISH)
            || stack.is(Items.CHORUS_FRUIT) || stack.is(Items.SUSPICIOUS_STEW)) return false;
        if (!gapples.isEnabled() && (stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE))) return false;
        return true;
    }

    private void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (eating) {
            mc.options.keyUse.setDown(false);
            if (previous >= 0) PlayerInv.select(previous);
        }
        eating = false;
        previous = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) return;
        if (eating) {
            boolean full = player.getFoodData().getFoodLevel() >= 20;
            if (!player.isUsingItem() || full || !edible(player.getMainHandItem())) stop();
            else mc.options.keyUse.setDown(true);
            return;
        }
        if (player.getFoodData().getFoodLevel() > hunger.get() || player.isUsingItem() || mc.options.keyAttack.isDown()) return;
        int best = -1;
        float bestValue = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = PlayerInv.get(i);
            if (!edible(stack)) continue;
            FoodProperties food = stack.get(DataComponents.FOOD);
            float value = food.nutrition() + food.saturation();
            if (value > bestValue) {
                bestValue = value;
                best = i;
            }
        }
        if (best < 0) return;
        previous = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(best);
        ItemUse.use();
        mc.options.keyUse.setDown(true);
        eating = true;
    }
}
