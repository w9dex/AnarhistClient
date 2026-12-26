package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class NoWeb extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "How you get through the web", "Grim", List.of("Grim", "Matrix Bypass")));

    public NoWeb() {
        super("NoWeb", "Removes the slowdown in cobwebs", Category.MOVEMENT);
    }

    private static boolean inWeb(Level level, LocalPlayer player) {
        return level.getBlockState(BlockPos.containing(player.getX(), player.getY(), player.getZ())).is(Blocks.COBWEB)
            || level.getBlockState(BlockPos.containing(player.getX(), player.getEyeY(), player.getZ())).is(Blocks.COBWEB);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !inWeb(mc.level, player)) return;
        Vec2 input = player.input.getMoveVector();
        boolean moving = input.lengthSquared() > 1.0e-4f;

        if (mode.is("Grim")) {
            double strafe = input.x;
            double forward = input.y;
            double length = Math.max(1, Math.sqrt(strafe * strafe + forward * forward));
            float yaw = player.getYRot() * Mth.DEG_TO_RAD;
            double speed = 0.5 / length;
            double x = (strafe * Mth.cos(yaw) - forward * Mth.sin(yaw)) * speed;
            double z = (forward * Mth.cos(yaw) + strafe * Mth.sin(yaw)) * speed;
            double y = mc.options.keyJump.isDown() ? 1.2 : mc.options.keyShift.isDown() ? -2 : 0;
            player.setDeltaMovement(x, y, z);
            return;
        }

        if (!moving) return;
        Vec3 motion = player.getDeltaMovement();
        if (player.onGround()) {
            player.jumpFromGround();
        } else if (player.getY() % 1.0 < 0.2) {
            player.setDeltaMovement(motion.x * 1.25, 0.22, motion.z * 1.25);
        } else {
            player.setDeltaMovement(motion.x * 1.1, motion.y, motion.z * 1.1);
        }
    }
}
