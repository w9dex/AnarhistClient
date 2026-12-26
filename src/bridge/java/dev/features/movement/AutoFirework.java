package dev.features.movement;

import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Items;

public class AutoFirework extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Boost Key", "Fire a rocket while gliding", KeybindSetting.NONE));
    private final BooleanSetting keepSpeed = add(new BooleanSetting("Keep Speed", "Fire on its own when the glide gets slow", false));
    private final NumberSetting minSpeed = add(new NumberSetting("Min Speed", "Blocks per second that count as too slow", 12, 4, 30, 1).visibleWhen(keepSpeed::isEnabled));
    private final NumberSetting cooldown = add(new NumberSetting("Cooldown", "Seconds between two rockets", 1.5, 0.5, 6, 0.1));

    private boolean requested;
    private int previous = -1;
    private long lastFired;

    public AutoFirework() {
        super("AutoFirework", "Fires rockets while flying with elytra", Category.MOVEMENT);
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Press && key.matches(event.key) && Minecraft.getInstance().gui.screen() == null) requested = true;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        if (previous >= 0) {
            PlayerInv.select(previous);
            previous = -1;
        }
        if (!player.isFallFlying() || mc.gui.screen() != null) {
            requested = false;
            return;
        }
        long now = System.currentTimeMillis();
        boolean ready = now - lastFired >= cooldown.get() * 1000;
        double speed = player.getDeltaMovement().length() * 20;
        boolean slow = keepSpeed.isEnabled() && speed < minSpeed.get() && ready;
        if (!(requested && ready) && !slow) return;
        requested = false;
        int rocket = PlayerInv.findHotbar(stack -> stack.is(Items.FIREWORK_ROCKET));
        if (rocket < 0) return;
        int selected = PlayerInv.inventory().getSelectedSlot();
        if (rocket != selected) {
            previous = selected;
            PlayerInv.select(rocket);
        }
        ItemUse.use();
        lastFired = now;
    }
}
