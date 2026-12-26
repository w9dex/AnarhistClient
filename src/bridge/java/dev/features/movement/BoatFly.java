package dev.features.movement;

import com.mojang.blaze3d.platform.InputConstants;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.KeybindSetting;
import dev.core.module.setting.NumberSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public class BoatFly extends Module {
    private static final double FLOAT_LIMIT = 0.03125;

    private final NumberSetting speed = add(new NumberSetting("Speed", "Horizontal speed, in blocks per tick", 1, 0.1, 5, 0.05));
    private final NumberSetting vertical = add(new NumberSetting("Vertical", "Speed up and down, in blocks per tick", 0.5, 0.05, 3, 0.05));
    private final KeybindSetting downKey = add(new KeybindSetting("Down Key", "The key that flies down. Unbound uses the sprint key, sneaking would get out of the boat", KeybindSetting.NONE));
    private final BooleanSetting faceLook = add(new BooleanSetting("Face Look", "Turns the boat where you look", true));
    private final BooleanSetting antiKick = add(new BooleanSetting("Anti Kick", "Drops the boat a little every few ticks so the server does not kick for floating", true));
    private final NumberSetting kickInterval = add(new NumberSetting("Kick Interval", "Ticks between the drops, the server kicks after 80", 40, 10, 75, 1));
    private final NumberSetting maxSpeed = add(new NumberSetting("Max Speed", "Cap on the whole speed, in blocks per tick. The vanilla server sets back past about 10", 9, 0.5, 10, 0.5));

    private static BoatFly instance;

    private int floatTicks;

    public BoatFly() {
        super("BoatFly", "Flies the boat you ride", Category.MOVEMENT);
        kickInterval.visibleWhen(antiKick::isEnabled);
        instance = this;
    }

    @Override
    protected void onEnable() {
        floatTicks = 0;
    }

    public static Vec3 motion(AbstractBoat boat) {
        BoatFly module = instance;
        if (module == null || !module.isEnabled()) return null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.getVehicle() != boat || boat.getControllingPassenger() != player || !boat.isLocalInstanceAuthoritative()) return null;
        return module.fly(player, boat);
    }

    private Vec3 fly(LocalPlayer player, AbstractBoat boat) {
        Minecraft mc = Minecraft.getInstance();
        if (faceLook.isEnabled()) boat.setYRot(player.getYRot());

        Vec2 keys = player.input.getMoveVector();
        double x = 0, z = 0;
        if (keys.lengthSquared() > 1.0e-4) {
            double yaw = Math.toRadians(player.getYRot());
            double length = Math.sqrt(keys.x * keys.x + keys.y * keys.y);
            double strafe = keys.x / length;
            double forward = keys.y / length;
            x = (strafe * Math.cos(yaw) - forward * Math.sin(yaw)) * speed.get();
            z = (forward * Math.cos(yaw) + strafe * Math.sin(yaw)) * speed.get();
        }

        boolean screen = mc.gui.screen() != null;
        boolean up = !screen && mc.options.keyJump.isDown();
        boolean down = !screen && downDown(mc);
        double y = up == down ? 0 : up ? vertical.get() : -vertical.get();

        if (y < -FLOAT_LIMIT || boat.onGround()) {
            floatTicks = 0;
        } else if (antiKick.isEnabled() && ++floatTicks >= kickInterval.getInt()) {
            y = -FLOAT_LIMIT - 0.01;
            floatTicks = 0;
        }

        Vec3 motion = new Vec3(x, y, z);
        double length = motion.length();
        if (length > maxSpeed.get()) motion = motion.scale(maxSpeed.get() / length);
        return motion;
    }

    private boolean downDown(Minecraft mc) {
        int key = downKey.get();
        if (key == KeybindSetting.NONE || KeybindSetting.isMouse(key)) return mc.options.keySprint.isDown();
        return InputConstants.isKeyDown(key);
    }
}
