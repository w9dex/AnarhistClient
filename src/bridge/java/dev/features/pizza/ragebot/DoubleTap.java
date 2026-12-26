package dev.features.pizza.ragebot;

import com.mojang.blaze3d.platform.InputConstants;
import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public class DoubleTap extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks from your click to the second one", 1, 0, 6, 1));

    private int countdown = -1;
    private boolean pressed;

    public DoubleTap() {
        super("DoubleTap", "Two shots for one click", Category.RAGEBOT);
    }

    @EventHandler
    private void onClick(MouseButtonEvent event) {
        if (event.button != InputConstants.MOUSE_BUTTON_LEFT || event.action != KeyAction.Press) return;
        if (Minecraft.getInstance().gui.screen() != null) return;
        countdown = delay.get().intValue();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        KeyMapping attack = mc.options.keyAttack;
        if (pressed) {
            attack.setDown(false);
            pressed = false;
        }
        if (countdown < 0) return;
        if (countdown-- > 0) return;
        attack.setDown(true);
        KeyMapping.click(InputConstants.getKey(attack.saveString()));
        pressed = true;
    }
}
