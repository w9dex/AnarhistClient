package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

import java.util.concurrent.ThreadLocalRandom;

public class ChestStealer extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", "Milliseconds between two stacks", 90, 0, 400, 5));
    private final NumberSetting firstDelay = add(new NumberSetting("First Delay", "Milliseconds to wait after the chest opens", 150, 0, 600, 10));
    private final BooleanSetting close = add(new BooleanSetting("Close", "Close the chest when it is empty", true));

    private AbstractContainerMenu menu;
    private long openedAt;
    private long next;

    public ChestStealer() {
        super("ChestStealer", "Takes everything out of open chests", Category.MISC);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null) return;
        if (!(mc.gui.screen() instanceof ContainerScreen) && !(mc.gui.screen() instanceof ShulkerBoxScreen)) {
            menu = null;
            return;
        }
        AbstractContainerMenu current = ((AbstractContainerScreen<?>) mc.gui.screen()).getMenu();
        long now = System.currentTimeMillis();
        if (current != menu) {
            menu = current;
            openedAt = now;
            next = now + firstDelay.getInt();
        }
        if (now < next || !current.getCarried().isEmpty()) return;
        var keys = mc.player.input.keyPresses;
        if (mc.player.isSprinting() || mc.player.isShiftKeyDown()
                || keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump()) {
            dev.game.entity.MoveInput.releaseAll();
            if (mc.player.isSprinting()) mc.player.setSprinting(false);
            return;
        }
        int containerSlots = current.slots.size() - 36;
        for (int i = 0; i < containerSlots; i++) {
            Slot slot = current.slots.get(i);
            if (!slot.hasItem()) continue;
            mc.gameMode.handleContainerInput(current.containerId, i, 0, ContainerInput.QUICK_MOVE, mc.player);
            int jitter = ThreadLocalRandom.current().nextInt(-15, 26);
            next = now + Math.max(0, delay.getInt() + jitter);
            return;
        }
        if (close.isEnabled() && now - openedAt > firstDelay.getInt()) mc.player.closeContainer();
    }
}
