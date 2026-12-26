package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.RotationProcess;
import dev.game.entity.MoveInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;

import java.util.List;

public class Step extends Module {
    private static final double VANILLA_STEP = 0.6;

    private final ModeSetting mode = add(new ModeSetting("Mode", "Jump: an ordinary jump when walking into a ledge, safe on Grim. Vanilla: a higher step height, flags on any anticheat",
        "Jump", List.of("Jump", "Vanilla")));
    private final NumberSetting height = add(new NumberSetting("Height", "The highest ledge it gets up, in blocks. A jump reaches a block and a quarter", 1, 0.6, 2.5, 0.1));
    private final NumberSetting reach = add(new NumberSetting("Reach", "How far ahead the ledge may be when it jumps, in blocks. Closer keeps more speed", 0.25, 0.05, 0.6, 0.05));

    private double savedBase = Double.NaN;

    public Step() {
        super("Step", "Gets up one block ledges, with a jump or a higher step", Category.MOVEMENT);
        reach.visibleWhen(() -> mode.is("Jump"));
    }

    @Override
    protected void onDisable() {
        restore();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) {
            savedBase = Double.NaN;
            return;
        }
        if (mode.is("Vanilla")) {
            raise(player);
            return;
        }
        restore();
        if (mc.gui.screen() != null || !player.onGround() || player.isShiftKeyDown() || player.isPassenger()
            || player.getAbilities().flying || player.isInWater() || player.isInLava() || player.onClimbable()) return;

        Vec2 keys = player.input.getMoveVector();
        if (keys.lengthSquared() < 1.0e-4) return;
        double yaw = Math.toRadians(RotationProcess.get().getMovementYaw(player.getYRot()));
        double x = keys.x * Math.cos(yaw) - keys.y * Math.sin(yaw);
        double z = keys.y * Math.cos(yaw) + keys.x * Math.sin(yaw);
        double length = Math.sqrt(x * x + z * z);
        double dx = x / length * reach.get();
        double dz = z / length * reach.get();

        AABB box = player.getBoundingBox();
        double top = Math.min(height.get(), 1.25);
        if (level.noCollision(player, box.move(dx, 0, dz))) return;
        if (level.noCollision(player, box.move(dx, VANILLA_STEP, dz))) return;
        if (!level.noCollision(player, box.move(dx, top, dz))) return;
        if (!level.noCollision(player, box.move(0, top, 0))) return;
        MoveInput.holdJump();
    }

    private void raise(LocalPlayer player) {
        AttributeInstance step = player.getAttribute(Attributes.STEP_HEIGHT);
        if (step == null) return;
        if (Double.isNaN(savedBase)) savedBase = step.getBaseValue();
        if (step.getBaseValue() != height.get()) step.setBaseValue(height.get());
    }

    private void restore() {
        if (Double.isNaN(savedBase)) return;
        LocalPlayer player = Minecraft.getInstance().player;
        AttributeInstance step = player == null ? null : player.getAttribute(Attributes.STEP_HEIGHT);
        if (step != null) step.setBaseValue(savedBase);
        savedBase = Double.NaN;
    }
}
