package dev.features.pizza.legitbot;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.features.pizza.logic.CherryAim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public class AutoStop extends AbstractStop {
    private final BooleanSetting onlyTarget = add(new BooleanSetting("Only On Enemy", "Only while an enemy is under the crosshair", true));
    private final NumberSetting range = add(new NumberSetting("Range", "How far the enemy may be", 64, 8, 128, 1).visibleWhen(this.onlyTarget::isEnabled));
    private final BooleanSetting sneak = add(new BooleanSetting("Sneak", "Also crouches while it holds you still, for the smaller spread of a crouched shot", false));

    private boolean stopping;
    private long lastAttack;

    public AutoStop() {
        super("AutoStop", "Stands you still while you shoot, for accurate first shots", Category.LEGITBOT);
    }

    @Override
    protected void onDisable() {
        stopping = false;
    }

    public static boolean stopping() {
        AutoStop module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AutoStop.class);
        return module != null && module.isEnabled() && module.stopping;
    }

    public static boolean sneaking() {
        AutoStop module = Ruhtles.MODULES == null ? null : Ruhtles.MODULES.get(AutoStop.class);
        return stopping() && module.sneak.isEnabled();
    }

    public static boolean canShoot() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !stopping()) return true;
        return player.getDeltaMovement().horizontalDistance() < 0.04 || !player.onGround();
    }

    public static void prepare(int ticks) {
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean rage = AimBot.rageHasTarget();
        if (mc.options.keyAttack.isDown()) lastAttack = System.currentTimeMillis();
        boolean silent = AimBot.silentHasTarget() && System.currentTimeMillis() - lastAttack < 450;
        stopping = player != null && mc.gui.screen() == null && (rage || silent || mc.options.keyAttack.isDown()
            && (!onlyTarget.isEnabled() || CherryAim.underCrosshair(range.get(), Wallbang.allowed()) != null));
        if (stopping) brake(player);
    }
}
