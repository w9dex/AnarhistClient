package dev.features.combat;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.combat.AttackUtil;
import dev.mixin.client.MinecraftClickInvoker;
import dev.mixin.client.MinecraftRightClickAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class AutoClicker extends Module {
    private static final int MAX_PER_TICK = 2;

    private final ModeSetting mode = add(new ModeSetting("Mode", "While Held: clicks only while you hold the button. Toggle: clicks on its own, for AFK farms",
        "While Held", List.of("While Held", "Toggle")));
    private final ModeSetting button = add(new ModeSetting("Button", "Which mouse button it clicks", "Left", List.of("Left", "Right", "Both")));
    private final NumberSetting leftMin = add(new NumberSetting("Left CPS Min", "Fewest left clicks per second", 9, 1, 20, 0.5).visibleWhen(() -> !button.is("Right")));
    private final NumberSetting leftMax = add(new NumberSetting("Left CPS Max", "Most left clicks per second", 12, 1, 20, 0.5).visibleWhen(() -> !button.is("Right")));
    private final NumberSetting rightMin = add(new NumberSetting("Right CPS Min", "Fewest right clicks per second", 5, 1, 20, 0.5).visibleWhen(() -> !button.is("Left")));
    private final NumberSetting rightMax = add(new NumberSetting("Right CPS Max", "Most right clicks per second", 7, 1, 20, 0.5).visibleWhen(() -> !button.is("Left")));
    private final BooleanSetting breakBlocks = add(new BooleanSetting("Break Blocks", "Keeps clicking while you look at a block, which stops normal mining", false)
        .visibleWhen(() -> !button.is("Right")));
    private final BooleanSetting holdUse = add(new BooleanSetting("Hold Use", "Keeps right click held while eating or drinking so it finishes", true)
        .visibleWhen(() -> mode.is("Toggle") && !button.is("Left")));
    private final BooleanSetting noScreen = add(new BooleanSetting("No Screen", "Only clicks when no menu is open", true));
    private final BooleanSetting weaponOnly = add(new BooleanSetting("Weapon Only", "Left clicks only with a sword, axe, trident or mace in hand", false)
        .visibleWhen(() -> !button.is("Right")));

    private long nextLeft;
    private long nextRight;
    private boolean holdingUse;

    public AutoClicker() {
        super("AutoClicker", "Clicks the mouse for you at a set speed", Category.COMBAT);
    }

    @Override
    protected void onEnable() {
        nextLeft = 0;
        nextRight = 0;
    }

    @Override
    protected void onDisable() {
        releaseUse();
    }

    private void releaseUse() {
        if (!holdingUse) return;
        holdingUse = false;
        Minecraft.getInstance().options.keyUse.setDown(false);
    }

    private static long interval(double a, double b) {
        double min = Math.min(a, b);
        double max = Math.max(a, b);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double cps = min + random.nextDouble() * (max - min);
        cps *= 1 + random.nextGaussian() * 0.06;
        return (long) (1000 / Math.max(0.5, Math.min(25, cps)));
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || player.isSpectator() || !player.isAlive()) {
            releaseUse();
            return;
        }
        if (mc.gui.screen() != null && (noScreen.isEnabled() || mode.is("Toggle"))) {
            releaseUse();
            return;
        }
        boolean toggle = mode.is("Toggle");
        long now = System.currentTimeMillis();
        MinecraftClickInvoker clicks = (MinecraftClickInvoker) mc;

        if (!button.is("Right")) {
            boolean wanted = toggle || mc.options.keyAttack.isDown();
            boolean onBlock = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
            boolean allowed = !player.isUsingItem() && (breakBlocks.isEnabled() || !onBlock)
                && (!weaponOnly.isEnabled() || AttackUtil.isWeapon(player.getMainHandItem()));
            if (!wanted || !allowed) {
                nextLeft = Math.max(nextLeft, now);
            } else {
                if (now - nextLeft > 500) nextLeft = now;
                for (int i = 0; i < MAX_PER_TICK && now >= nextLeft; i++) {
                    clicks.ruhtles$startAttack();
                    nextLeft += interval(leftMin.get(), leftMax.get());
                }
            }
        }

        if (!button.is("Left")) {
            if (toggle && holdUse.isEnabled()) {
                if (player.isUsingItem()) {
                    if (!mc.options.keyUse.isDown()) {
                        mc.options.keyUse.setDown(true);
                        holdingUse = true;
                    }
                } else {
                    releaseUse();
                }
            } else {
                releaseUse();
            }
            boolean wanted = toggle || mc.options.keyUse.isDown();
            if (!wanted || player.isUsingItem()) {
                nextRight = Math.max(nextRight, now);
            } else {
                // Keep vanilla from adding its own repeat clicks on top of ours.
                ((MinecraftRightClickAccessor) mc).setRightClickDelay(4);
                if (now - nextRight > 500) nextRight = now;
                for (int i = 0; i < MAX_PER_TICK && now >= nextRight; i++) {
                    clicks.ruhtles$startUseItem();
                    nextRight += interval(rightMin.get(), rightMax.get());
                    if (player.isUsingItem()) {
                        if (toggle && holdUse.isEnabled()) {
                            mc.options.keyUse.setDown(true);
                            holdingUse = true;
                        }
                        break;
                    }
                }
            }
        } else {
            releaseUse();
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        holdingUse = false;
        nextLeft = 0;
        nextRight = 0;
    }
}
