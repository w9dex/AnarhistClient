package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;

public class AutoWalk extends Module {
    private final BooleanSetting stopOnKey = add(new BooleanSetting("Stop On Key", "Pressing a movement key turns it off", true));
    private final BooleanSetting jump = add(new BooleanSetting("Jump", "Jump over single blocks in the way", true));

    private int grace;

    public AutoWalk() {
        super("AutoWalk", "Walks forward on its own", Category.MISC);
    }

    @Override
    protected void onEnable() {
        grace = 5;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (grace > 0) grace--;
        else if (stopOnKey.isEnabled() && (mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown())) {
            setEnabled(false);
            return;
        }
        if (mc.gui.screen() != null) return;
        MoveInput.holdForward();
        if (jump.isEnabled() && mc.player.horizontalCollision && mc.player.onGround()) MoveInput.holdJump();
    }
}
