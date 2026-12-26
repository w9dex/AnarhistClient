package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class Parkour extends Module {
    private static final double GROUND_FRICTION = 0.546;

    private final NumberSetting minDrop = add(new NumberSetting("Min Drop", "Only edges with at least this much drop behind them, in blocks. Steps down a stair or a slab are walked", 1, 0.6, 4, 0.1));
    private final BooleanSetting onlySprinting = add(new BooleanSetting("Only Sprinting", "Only jumps while sprinting", false));

    public Parkour() {
        super("Parkour", "Jumps by itself at the very edge of a block", Category.MOVEMENT);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null || mc.gui.screen() != null) return;
        if (!player.onGround() || player.isShiftKeyDown() || player.isPassenger() || player.getAbilities().flying
            || player.isInWater() || player.isInLava() || player.onClimbable()) return;
        if (onlySprinting.isEnabled() && !player.isSprinting()) return;
        if (!movementKeyDown(mc)) return;

        Vec3 motion = player.getDeltaMovement();
        double ahead = 1 / GROUND_FRICTION;
        double dx = motion.x * ahead;
        double dz = motion.z * ahead;
        if (dx * dx + dz * dz < 1.0e-4) return;

        AABB box = player.getBoundingBox();
        AABB next = box.move(dx, 0, dz);
        if (supported(level, player, next, 0.6)) return;
        if (supported(level, player, next, minDrop.get())) return;
        if (!level.noCollision(player, box.move(0, 0.5, 0))) return;
        MoveInput.holdJump();
    }

    private static boolean supported(Level level, LocalPlayer player, AABB box, double depth) {
        AABB probe = new AABB(box.minX, box.minY - depth, box.minZ, box.maxX, box.minY - 0.001, box.maxZ);
        return !level.noCollision(player, probe);
    }

    private static boolean movementKeyDown(Minecraft mc) {
        return mc.player.input.getMoveVector().lengthSquared() > 1.0e-4
            || mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown();
    }
}
