package dev.features.combat;

import dev.features.combat.aura.AttackAura;
import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

public class Criticals extends Module {
    public Criticals() {
        super("Criticals", "Small hop before the aura's hits so they crit. With the aura's Grim on it is a normal jump", Category.COMBAT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !player.onGround() || player.getAttackStrengthScale(0.5f) < 1) return;
        AttackAura aura = Ruhtles.MODULES.get(AttackAura.class);
        if (aura.getTarget() == null) return;
        if (aura.isGrimOn()) {
            dev.game.entity.MoveInput.holdJump();
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, 0.04, motion.z);
    }
}
