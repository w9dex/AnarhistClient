package dev.features.combat;

import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Taps sneak right after your hit lands, which drops the sprint so the next hit knocks back fully again. */
public class ShiftTap extends Module {
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks after the hit before sneak is pressed", 0, 0, 10, 1));
    private final NumberSetting length = add(new NumberSetting("Length", "How many ticks sneak is held", 2, 1, 10, 1));
    private final BooleanSetting onlyPlayers = add(new BooleanSetting("Only Players", "Only after hitting a player, not mobs", true));
    private final BooleanSetting onlySprinting = add(new BooleanSetting("Only Sprinting", "Only when you were sprinting at the hit", true));

    private int wait = -1;
    private int hold;

    public ShiftTap() {
        super("ShiftTap", "Taps sneak after you hit someone to reset the sprint for more knockback", Category.COMBAT);
    }

    @Override
    protected void onDisable() {
        wait = -1;
        hold = 0;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onAttack(AttackEntityEvent event) {
        if (event.isCancelled()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || event.entity == player || !(event.entity instanceof LivingEntity)) return;
        if (onlyPlayers.isEnabled() && !(event.entity instanceof Player)) return;
        if (onlySprinting.isEnabled() && !player.isSprinting()) return;
        wait = delay.getInt();
        hold = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || player.isPassenger() || player.getAbilities().flying) {
            wait = -1;
            hold = 0;
            return;
        }
        if (wait >= 0) {
            if (wait-- > 0) return;
            hold = length.getInt();
        }
        if (hold <= 0) return;
        hold--;
        MoveInput.holdShift();
    }
}
