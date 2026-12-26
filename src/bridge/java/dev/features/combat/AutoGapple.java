package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.combat.CombatMemory;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Items;

public class AutoGapple extends Module {
    private final NumberSetting health = add(new NumberSetting("Health", "Eat below this many hearts", 6, 1, 10, 0.5));
    private final BooleanSetting combatOnly = add(new BooleanSetting("Combat Only", "Only while fighting", true));
    private final BooleanSetting enchanted = add(new BooleanSetting("Enchanted First", "Use enchanted golden apples first", false));
    private final BooleanSetting skipAbsorbing = add(new BooleanSetting("Skip If Absorbing", "Wait while the last apple's absorption lasts", true));

    private int previous = -1;
    private boolean eating;

    public AutoGapple() {
        super("AutoGapple", "Eats golden apples when your health gets low", Category.COMBAT);
    }

    @Override
    protected void onDisable() {
        stop();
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
            boolean apple = player.getMainHandItem().is(Items.GOLDEN_APPLE) || player.getMainHandItem().is(Items.ENCHANTED_GOLDEN_APPLE);
            if (!player.isUsingItem() || !apple) stop();
            else mc.options.keyUse.setDown(true);
            return;
        }
        if (player.getHealth() > health.get() * 2 || player.isUsingItem()) return;
        if (skipAbsorbing.isEnabled() && player.getAbsorptionAmount() > 0) return;
        if (combatOnly.isEnabled() && CombatMemory.get().target() == null && player.hurtTime == 0) return;
        int slot = enchanted.isEnabled() ? PlayerInv.findHotbar(stack -> stack.is(Items.ENCHANTED_GOLDEN_APPLE)) : -1;
        if (slot < 0) slot = PlayerInv.findHotbar(stack -> stack.is(Items.GOLDEN_APPLE));
        if (slot < 0) slot = PlayerInv.findHotbar(stack -> stack.is(Items.ENCHANTED_GOLDEN_APPLE));
        if (slot < 0 || player.getCooldowns().isOnCooldown(PlayerInv.get(slot))) return;
        previous = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(slot);
        ItemUse.use();
        mc.options.keyUse.setDown(true);
        eating = true;
    }
}
