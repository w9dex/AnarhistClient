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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;

public class AutoTotem extends Module {
    private final BooleanSetting always = add(new BooleanSetting("Always", "Keep a totem in the offhand all the time", false));
    private final NumberSetting health = add(new NumberSetting("Health", "Danger below this many hearts", 5, 1, 10, 0.5).visibleWhen(() -> !always.isEnabled()));
    private final BooleanSetting falls = add(new BooleanSetting("Falls", "A fall that would kill you counts as danger", true).visibleWhen(() -> !always.isEnabled()));

    public AutoTotem() {
        super("AutoTotem", "Puts a totem in the offhand when you are in danger", Category.PLAYER);
    }

    private boolean danger(LocalPlayer player) {
        if (always.isEnabled()) return true;
        float hp = player.getHealth() + player.getAbsorptionAmount();
        if (hp <= health.get() * 2) return true;
        return falls.isEnabled() && player.fallDistance - 3 >= hp;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) return;
        if (!danger(player) || InventoryActions.get().urgentPending() || !InventoryActions.canClick()) return;
        int totem = PlayerInv.find(stack -> stack.is(Items.TOTEM_OF_UNDYING));
        if (totem < 0) return;
        InventoryActions.get().enqueue(true, InventoryActions.Click.swap(InventoryActions.menuSlot(totem), Inventory.SLOT_OFFHAND));
    }
}
