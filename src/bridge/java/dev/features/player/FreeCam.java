package dev.features.player;

import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

public class FreeCam extends Module {
    private final NumberSetting speed = add(new NumberSetting("Speed", "Blocks per tick", 0.8, 0.1, 4, 0.05));

    private static volatile FreeCam instance;
    private Vec3 position = Vec3.ZERO;
    private Vec3 previous = Vec3.ZERO;
    private float yaw;
    private float pitch;
    private Input keys = Input.EMPTY;

    public FreeCam() {
        super("FreeCam", "Fly the camera freely, the body stays", Category.PLAYER);
        instance = this;
    }

    public static boolean active() {
        FreeCam module = instance;
        return module != null && module.isEnabled() && Minecraft.getInstance().player != null;
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            setEnabled(false);
            return;
        }
        position = mc.player.getEyePosition();
        previous = position;
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        keys = Input.EMPTY;
    }

    public static boolean capture(Input input) {
        if (!active()) return false;
        instance.keys = input;
        return true;
    }

    public static void turn(double dx, double dy) {
        FreeCam module = instance;
        module.yaw += (float) dx * 0.15f;
        module.pitch = Mth.clamp(module.pitch + (float) dy * 0.15f, -90, 90);
    }

    public static float yaw() {
        return instance.yaw;
    }

    public static float pitch() {
        return instance.pitch;
    }

    public static Vec3 position(float partialTicks) {
        return instance.previous.lerp(instance.position, partialTicks);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            setEnabled(false);
            return;
        }
        previous = position;
        double forward = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        double strafe = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        double up = (keys.jump() ? 1 : 0) - (keys.shift() ? 1 : 0);
        double rad = Math.toRadians(yaw);
        Vec3 look = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
        Vec3 side = new Vec3(look.z, 0, -look.x);
        Vec3 move = look.scale(forward).add(side.scale(strafe)).add(0, up, 0);
        if (move.lengthSqr() > 1.0e-6) {
            double boost = keys.sprint() || mc.options.keySprint.isDown() ? 2 : 1;
            position = position.add(move.normalize().scale(speed.get() * boost));
        }
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        if (Minecraft.getInstance().gui.screen() == null && event.action != KeyAction.Release && (event.button == 1 || event.button == 3)) event.setCancelled(true);
    }
}
