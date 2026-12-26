package dev.features.combat;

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
import net.minecraft.world.item.Items;

public class AutoSoup extends Module {
    private final NumberSetting health = add(new NumberSetting("Health", "Use a soup below this many hearts", 7, 1, 10, 0.5));
    private final BooleanSetting dropBowls = add(new BooleanSetting("Drop Bowls", "Throw the empty bowl away", true));

    private enum Step { IDLE, USED, DROPPED }

    private Step step = Step.IDLE;
    private int previous = -1;

    public AutoSoup() {
        super("AutoSoup", "Uses soups when your health is low", Category.COMBAT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null) return;
        switch (step) {
            case IDLE -> {
                if (player.getHealth() > health.get() * 2 || player.isUsingItem()) return;
                int soup = PlayerInv.findHotbar(stack -> stack.is(Items.MUSHROOM_STEW));
                if (soup < 0) return;
                previous = PlayerInv.inventory().getSelectedSlot();
                PlayerInv.select(soup);
                ItemUse.use();
                step = Step.USED;
            }
            case USED -> {
                if (dropBowls.isEnabled() && player.getMainHandItem().is(Items.BOWL)) mc.gameMode.dropItem(player, true);
                step = Step.DROPPED;
            }
            case DROPPED -> {
                if (previous >= 0) PlayerInv.select(previous);
                previous = -1;
                step = Step.IDLE;
            }
        }
    }
}
