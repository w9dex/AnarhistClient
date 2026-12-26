package dev.features.pizza.ragebot;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.MoveFix;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

public class AutoStrafe extends Module {
    private final NumberSetting deadzone = add(new NumberSetting("Deadzone", "How many degrees off before a side key is pressed", 4, 0, 30, 0.5));
    private final BooleanSetting onlyMoving = add(new BooleanSetting("Only Moving", "Only while you hold a movement key or jump", true));
    private final BooleanSetting autoTurn = add(new BooleanSetting("Auto Turn",
        "While you do not turn the camera, strafe on by itself with a silent turn of the movement", true));

    private float lastYaw;
    private float yawTurn;
    private boolean zig;

    public AutoStrafe() {
        super("AutoStrafe", "Strafes in the air for you, synced to how you turn the camera", Category.RAGEBOT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float yaw = mc.player.getYRot();
        yawTurn = yawTurn * 0.3f + Mth.wrapDegrees(yaw - lastYaw) * 0.7f;
        lastYaw = yaw;
        zig = !zig;
    }

    public static Input apply(Input keys) {
        AutoStrafe module = Ruhtles.MODULES.get(AutoStrafe.class);
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (module == null || !module.isEnabled() || player == null || player.onGround() || player.isInWater()
            || player.isInLava() || player.onClimbable() || player.isPassenger() || player.getAbilities().flying) return keys;
        if (keys.left() || keys.right()) return keys;
        boolean moving = keys.forward() || keys.backward() || keys.jump();
        if (module.onlyMoving.isEnabled() && !moving) return keys;
        return module.strafe(mc, player, keys);
    }

    private Input strafe(Minecraft mc, LocalPlayer player, Input keys) {
        float camera = player.getYRot();
        boolean turning = Math.abs(yawTurn) >= Math.max(0.3f, deadzone.getFloat() / 8);
        if (turning) {
            boolean left = yawTurn < 0;
            return new Input(false, false, left, !left, keys.jump(), keys.shift(), keys.sprint());
        }
        if (!autoTurn.isEnabled()) return keys;

        Vec3 v = player.getDeltaMovement();
        double speed = v.horizontalDistance();
        if (speed < 0.05) return keys;
        float flight = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
        float off = Mth.wrapDegrees(camera - flight);
        if (Math.abs(off) > 150) return keys;
        boolean left = Math.abs(off) < deadzone.getFloat() ? zig : off < 0;

        double accel = player.isSprinting() ? 0.026 : 0.02;
        float angle = (float) Math.toDegrees(Math.atan2(speed, accel));
        float wish = flight + (left ? -angle : angle);

        if (!mc.options.keyAttack.isDown()) {
            float sent = wish + (left ? 90 : -90);
            new RotationRequest(new Rotation(sent, player.getXRot()))
                .priority(10)
                .silent(true)
                .moveFix(MoveFix.FOCUSED)
                .gcd(true)
                .speed(180)
                .timeout(2)
                .submit();
        }
        return toward(player, wish, keys);
    }

    private static Input toward(LocalPlayer player, float wish, Input keys) {
        double move = Math.toRadians(RotationProcess.get().getMovementYaw(player.getYRot()));
        double wantX = -Math.sin(Math.toRadians(wish));
        double wantZ = Math.cos(Math.toRadians(wish));
        double sin = Math.sin(move);
        double cos = Math.cos(move);
        int bestForward = 0, bestStrafe = 1;
        double bestDot = Double.NEGATIVE_INFINITY;
        for (int f = -1; f <= 1; f++) {
            for (int s = -1; s <= 1; s++) {
                if (f == 0 && s == 0) continue;
                double length = f != 0 && s != 0 ? Math.sqrt(2) : 1;
                double dot = ((s * cos - f * sin) * wantX + (f * cos + s * sin) * wantZ) / length;
                if (dot > bestDot) {
                    bestDot = dot;
                    bestForward = f;
                    bestStrafe = s;
                }
            }
        }
        return new Input(bestForward > 0, bestForward < 0, bestStrafe > 0, bestStrafe < 0, keys.jump(), keys.shift(), keys.sprint());
    }
}
