package dev.features.pizza.legitbot;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.features.pizza.logic.CherryAim;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class TriggerBot extends Module {
    private final NumberSetting delayMin = add(new NumberSetting("Delay Min", "Milliseconds from seeing to shooting", 40, 0, 400, 5));
    private final NumberSetting delayMax = add(new NumberSetting("Delay Max", "", 90, 0, 400, 5));
    private final NumberSetting interval = add(new NumberSetting("Interval", "Milliseconds between shots", 120, 30, 1000, 10));
    private final NumberSetting range = add(new NumberSetting("Range", "Blocks", 80, 5, 200, 5));

    private long seenAt;
    private long wait;
    private long lastShot;
    private boolean pressed;
    private boolean primed;

    public TriggerBot() {
        super("Trigger", "Shoots when the crosshair is on a visible enemy", Category.LEGITBOT);
    }

    @Override
    protected void onDisable() {
        release();
    }

    private KeyMapping key() {
        Minecraft mc = Minecraft.getInstance();
        return mc.options.keyAttack;
    }

    private void release() {
        if (pressed) {
            key().setDown(false);
            pressed = false;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        release();
        if (mc.player == null || mc.gui.screen() != null) {
            seenAt = 0;
            return;
        }
        long now = System.currentTimeMillis();
        boolean silent = AimBot.silentReady();
        if (!silent && CherryAim.underCrosshair(range.get(), Wallbang.allowed()) == null) {
            seenAt = 0;
            return;
        }
        dev.features.pizza.ragebot.AutoScope.request(this);
        if (seenAt == 0) {
            seenAt = now;
            long min = Math.min(delayMin.get().longValue(), delayMax.get().longValue());
            long max = Math.max(delayMin.get().longValue(), delayMax.get().longValue());
            wait = min + (max > min ? ThreadLocalRandom.current().nextLong(max - min + 1) : 0);
        }
        if (now - seenAt < wait || now - lastShot < interval.get()) return;
        if (!AutoStop.canShoot() || !dev.features.pizza.ragebot.AutoScope.canShoot()) return;
        if (silent && !primed) {
            AimBot.silentShot();
            primed = true;
            return;
        }
        primed = false;
        KeyMapping key = key();
        key.setDown(true);
        KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(key.saveString()));
        pressed = true;
        lastShot = now;
    }
}
