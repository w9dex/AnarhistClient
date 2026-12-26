package dev.features.movement;

import dev.core.event.entity.player.PlayerMoveEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.MoveFix;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class Strafe extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Vanilla: the speed turns with the keys at once. Smooth: it turns a share a tick. Grim: sprints any direction through the sent yaw, nothing a prediction check can catch",
        "Vanilla", List.of("Vanilla", "Smooth", "Grim")));
    private final NumberSetting turn = add(new NumberSetting("Turn", "How much of the way the speed turns each tick", 0.6, 0.1, 1, 0.05)
        .visibleWhen(() -> mode.is("Smooth")));
    private final BooleanSetting ground = add(new BooleanSetting("Ground", "On the ground too, not only in the air", false)
        .visibleWhen(() -> !mode.is("Grim")));
    private final BooleanSetting stop = add(new BooleanSetting("Stop", "Without keys the speed stops at once instead of sliding on", false)
        .visibleWhen(() -> !mode.is("Grim")));

    public Strafe() {
        super("Strafe", "Your speed turns with the keys at once in the air", Category.MOVEMENT);
    }

    private static boolean usable(LocalPlayer player) {
        return !player.isPassenger() && !player.getAbilities().flying && !player.isInWater() && !player.isInLava()
            && !player.onClimbable() && !player.isFallFlying();
    }

    static Vec3 keyDirection(LocalPlayer player) {
        Vec2 keys = player.input.getMoveVector();
        if (keys.lengthSquared() < 1.0e-4f) return null;
        double length = Math.sqrt(keys.x * keys.x + keys.y * keys.y);
        double strafe = keys.x / length, forward = keys.y / length;
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        return new Vec3(strafe * cos - forward * sin, 0, forward * cos + strafe * sin);
    }

    @EventHandler
    private void onMove(PlayerMoveEvent event) {
        if (mode.is("Grim") || event.type != MoverType.SELF) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !usable(player)) return;
        if (!ground.isEnabled() && player.onGround()) return;

        Vec3 motion = player.getDeltaMovement();
        Vec3 direction = keyDirection(player);
        double speed = Math.hypot(motion.x, motion.z);
        double x, z;
        if (direction == null) {
            if (!stop.isEnabled()) return;
            x = 0;
            z = 0;
        } else if (mode.is("Smooth")) {
            double share = turn.get();
            double cx = speed > 1.0e-4 ? motion.x / speed : direction.x;
            double cz = speed > 1.0e-4 ? motion.z / speed : direction.z;
            double nx = cx + (direction.x - cx) * share, nz = cz + (direction.z - cz) * share;
            double n = Math.hypot(nx, nz);
            if (n < 1.0e-6) return;
            x = nx / n * speed;
            z = nz / n * speed;
        } else {
            x = direction.x * speed;
            z = direction.z * speed;
        }
        event.movement = new Vec3(x, event.movement.y, z);
        player.setDeltaMovement(x, motion.y, z);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (!mode.is("Grim")) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !usable(player)) return;

        Options keys = mc.options;
        int forward = (keys.keyUp.isDown() ? 1 : 0) - (keys.keyDown.isDown() ? 1 : 0);
        int right = (keys.keyRight.isDown() ? 1 : 0) - (keys.keyLeft.isDown() ? 1 : 0);
        if (forward == 0 && right == 0 || forward == 1 && right == 0) return;

        float offset = (float) Math.toDegrees(Math.atan2(right, forward));
        new RotationRequest(new Rotation(player.getYRot() + offset, player.getXRot()))
            .priority(10)
            .silent(true)
            .moveFix(MoveFix.FREE)
            .speed(180)
            .timeout(1)
            .submit();
    }
}
