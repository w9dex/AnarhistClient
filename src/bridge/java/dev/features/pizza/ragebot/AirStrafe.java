package dev.features.pizza.ragebot;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public class AirStrafe extends Module {
    private final dev.core.module.setting.BooleanSetting onlyInAir = add(new dev.core.module.setting.BooleanSetting("Only In Air",
        "Steer only in the air, off also steers on the ground without the gain", true));
    private final NumberSetting turn = add(new NumberSetting("Turn", "How much of the flight follows the keys each tick", 0.35, 0.05, 1, 0.05));
    private final NumberSetting gain = add(new NumberSetting("Gain", "Speed added per tick while steering, percent", 1.5, 0, 6, 0.25));
    private final NumberSetting cap = add(new NumberSetting("Max Speed", "Blocks per tick the strafe never goes over", 0.34, 0.2, 0.6, 0.01));

    private final dev.core.module.setting.BooleanSetting boost = add(new dev.core.module.setting.BooleanSetting("Jump Boost",
        "A little extra speed the moment you jump off the ground", false));
    private final NumberSetting boostAmount = add(new NumberSetting("Boost", "How much speed the jump adds, percent", 5, 1, 25, 1)
        .visibleWhen(this.boost::isEnabled));

    private boolean wasOnGround;

    public AirStrafe() {
        super("AirStrafe", "CS air strafing: steer in the air with a small, capped gain", Category.RAGEBOT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        boolean ground = player.onGround();
        boolean tookOff = wasOnGround && !ground && player.getDeltaMovement().y > 0;
        wasOnGround = ground;
        if (tookOff && boost.isEnabled()) {
            Vec3 m = player.getDeltaMovement();
            double s = Math.sqrt(m.x * m.x + m.z * m.z);
            if (s > 0.05) {
                double boosted = Math.min(s * (1 + boostAmount.get() / 100), Math.max(s, cap.get() * 1.15));
                player.setDeltaMovement(m.x / s * boosted, m.y, m.z / s * boosted);
            }
        }
        if (ground && onlyInAir.isEnabled()) return;
        if (player.isInWater() || player.isInLava() || player.getAbilities().flying
            || player.onClimbable() || player.isPassenger()) return;
        Vec2 input = player.input.getMoveVector();
        if (input.lengthSquared() < 1.0e-4) return;

        Vec3 motion = player.getDeltaMovement();
        double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (speed < 0.05) return;

        double yaw = Math.toRadians(player.getYRot());
        double forward = input.y;
        double strafe = input.x;
        double wishX = strafe * Math.cos(yaw) - forward * Math.sin(yaw);
        double wishZ = forward * Math.cos(yaw) + strafe * Math.sin(yaw);
        double wishLength = Math.sqrt(wishX * wishX + wishZ * wishZ);
        wishX /= wishLength;
        wishZ /= wishLength;

        double dirX = motion.x / speed;
        double dirZ = motion.z / speed;
        double t = turn.get();
        double newX = dirX + (wishX - dirX) * t;
        double newZ = dirZ + (wishZ - dirZ) * t;
        double length = Math.sqrt(newX * newX + newZ * newZ);
        if (length < 1.0e-6) return;
        double newSpeed = ground ? speed : Math.min(speed * (1 + gain.get() / 100), Math.max(speed, cap.get()));
        player.setDeltaMovement(newX / length * newSpeed, motion.y, newZ / length * newSpeed);
    }
}
