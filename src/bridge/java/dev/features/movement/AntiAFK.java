package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;
import java.util.Random;

public class AntiAFK extends Module {
    private final NumberSetting idle = add(new NumberSetting("Idle", "Seconds without input before it starts", 30, 5, 300, 5));
    private final NumberSetting interval = add(new NumberSetting("Interval", "Seconds between two actions, give or take", 12, 3, 120, 1));
    private final MultiModeSetting actions = add(new MultiModeSetting("Actions", "What it may do",
        List.of("Walk", "Look", "Jump", "Sneak"), "Walk", "Look", "Jump", "Sneak"));

    private final Random random = new Random();
    private long lastInput;
    private long nextAction;
    private int walkTicks;
    private int sneakTicks;
    private float lookTarget = Float.NaN;

    public AntiAFK() {
        super("AntiAFK", "Small random actions so you are not kicked for idling", Category.MISC);
    }

    @Override
    protected void onEnable() {
        lastInput = System.currentTimeMillis();
        nextAction = 0;
    }

    private boolean anyKey(Minecraft mc) {
        return mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown()
            || mc.options.keyJump.isDown() || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        long now = System.currentTimeMillis();
        if (anyKey(mc) || mc.gui.screen() != null && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            lastInput = now;
            walkTicks = 0;
            sneakTicks = 0;
            lookTarget = Float.NaN;
            return;
        }
        if (now - lastInput < idle.get() * 1000) return;

        if (sneakTicks > 0) {
            sneakTicks--;
            MoveInput.holdShift();
            return;
        }
        if (walkTicks > 0) {
            walkTicks--;
            MoveInput.holdForward();
            return;
        }
        if (!Float.isNaN(lookTarget)) {
            float step = (lookTarget - player.getYRot()) * 0.25f;
            player.setYRot(player.getYRot() + step);
            if (Math.abs(lookTarget - player.getYRot()) < 1) lookTarget = Float.NaN;
            return;
        }
        if (now < nextAction) return;
        nextAction = now + (long) ((interval.get() * (0.6 + random.nextDouble() * 0.8)) * 1000);

        List<String> enabled = actions.get().stream().toList();
        if (enabled.isEmpty()) return;
        switch (enabled.get(random.nextInt(enabled.size()))) {
            case "Walk" -> {
                player.setYRot(player.getYRot() + (random.nextFloat() - 0.5f) * 120);
                walkTicks = 3 + random.nextInt(6);
            }
            case "Look" -> lookTarget = player.getYRot() + (random.nextFloat() - 0.5f) * 140;
            case "Jump" -> MoveInput.holdJump();
            default -> sneakTicks = 4 + random.nextInt(6);
        }
    }
}
