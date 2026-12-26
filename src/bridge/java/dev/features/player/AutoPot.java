package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

public class AutoPot extends Module {
    private static final int PRIORITY = 60;

    private final NumberSetting health = add(new NumberSetting("Health", "Throw below this many hearts", 6, 1, 10, 0.5));
    private final NumberSetting cooldown = add(new NumberSetting("Cooldown", "Ticks between two potions", 12, 2, 40, 1));

    private int potion = -1;
    private int previous = -1;
    private int aiming;
    private int wait;

    public AutoPot() {
        super("AutoPot", "Throws healing potions when your health is low", Category.PLAYER);
    }

    private static boolean healing(ItemStack stack) {
        if (!stack.is(Items.SPLASH_POTION)) return false;
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().equals(MobEffects.INSTANT_HEALTH) || effect.getEffect().equals(MobEffects.REGENERATION)) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (previous >= 0 && potion < 0) {
            PlayerInv.select(previous);
            previous = -1;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (potion < 0) {
            if (mc.gui.screen() != null || player.isUsingItem() || player.getHealth() > health.get() * 2) return;
            potion = PlayerInv.findHotbar(AutoPot::healing);
            aiming = 0;
            if (potion < 0) return;
        }
        if (!healing(PlayerInv.get(potion)) || ++aiming > 12) {
            potion = -1;
            return;
        }
        if (!ItemUse.lookDown(88, PRIORITY)) return;
        previous = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(potion);
        ItemUse.use();
        potion = -1;
        wait = cooldown.getInt();
    }
}
