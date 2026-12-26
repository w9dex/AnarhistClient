package dev.features.movement;

import dev.boot.Ruhtles;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.features.combat.aura.AttackAura;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public class TargetStrafe extends Module {
    private final NumberSetting radius = add(new NumberSetting("Radius", "How far from the target it circles, in blocks", 2.5, 1, 5, 0.1));
    private final NumberSetting maxDistance = add(new NumberSetting("Max Distance", "Only circles targets this close, in blocks", 8, 3, 16, 0.5));
    private final BooleanSetting holdForward = add(new BooleanSetting("Hold Forward", "Only while W is held, let go of it to walk freely", true));
    private final BooleanSetting avoidVoid = add(new BooleanSetting("Avoid Void", "Turns round before a drop deeper than the fall depth", true));
    private final NumberSetting fallDepth = add(new NumberSetting("Fall Depth", "The deepest drop it walks down, in blocks", 3, 1, 10, 1));
    private final BooleanSetting avoidLava = add(new BooleanSetting("Avoid Lava", "Turns round before lava and fire", true));
    private final BooleanSetting keys = add(new BooleanSetting("Switch Keys", "A and D turn the direction round", true));

    private static TargetStrafe instance;

    private int direction = 1;
    private int switchCooldown;
    private boolean leftWasDown, rightWasDown;

    public TargetStrafe() {
        super("TargetStrafe", "Circles the AttackAura target by steering the movement keys", Category.MOVEMENT);
        fallDepth.visibleWhen(avoidVoid::isEnabled);
        instance = this;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (switchCooldown > 0) switchCooldown--;
        Minecraft mc = Minecraft.getInstance();
        boolean left = mc.options.keyLeft.isDown();
        boolean right = mc.options.keyRight.isDown();
        if (keys.isEnabled()) {
            if (left && !leftWasDown) direction = 1;
            if (right && !rightWasDown) direction = -1;
        }
        leftWasDown = left;
        rightWasDown = right;
    }

    public static Input apply(LocalPlayer player, Input input) {
        TargetStrafe module = instance;
        if (module == null || !module.isEnabled()) return input;
        return module.steer(player, input);
    }

    private Input steer(LocalPlayer player, Input input) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || mc.gui.screen() != null || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()) return input;
        if (holdForward.isEnabled() && !mc.options.keyUp.isDown()) return input;
        Entity target = Ruhtles.MODULES.get(AttackAura.class).getTarget();
        if (target == null || !target.isAlive()) return input;

        double rx = player.getX() - target.getX();
        double rz = player.getZ() - target.getZ();
        double distance = Math.sqrt(rx * rx + rz * rz);
        if (distance > maxDistance.get()) return input;

        double[] want = wish(target, rx, rz, distance, direction);
        if (switchCooldown == 0 && blocked(player, level, want)) {
            double[] other = wish(target, rx, rz, distance, -direction);
            if (!blocked(player, level, other)) {
                direction = -direction;
                want = other;
            }
            switchCooldown = 10;
        }
        return keysFor(player, input, want[0], want[1]);
    }

    private double[] wish(Entity target, double rx, double rz, double distance, int dir) {
        double r = radius.get();
        double angle = distance < 1.0e-3 ? 0 : Math.atan2(rz, rx);
        double step = Math.min(1 / r, 0.8) * dir;
        double goalX = target.getX() + Math.cos(angle + step) * r;
        double goalZ = target.getZ() + Math.sin(angle + step) * r;
        LocalPlayer player = Minecraft.getInstance().player;
        double x = goalX - player.getX();
        double z = goalZ - player.getZ();
        double length = Math.max(1.0e-6, Math.sqrt(x * x + z * z));
        return new double[]{x / length, z / length};
    }

    private boolean blocked(LocalPlayer player, Level level, double[] want) {
        AABB box = player.getBoundingBox();
        AABB near = box.move(want[0] * 0.5, 0, want[1] * 0.5);
        if (!level.noCollision(player, near) && !level.noCollision(player, near.move(0, 0.6, 0))) return true;
        AABB ahead = box.move(want[0], 0, want[1]);
        if (avoidVoid.isEnabled()) {
            AABB probe = new AABB(ahead.minX, ahead.minY - fallDepth.get(), ahead.minZ, ahead.maxX, ahead.minY - 0.001, ahead.maxZ);
            if (level.noCollision(player, probe) && !fluidBelow(level, ahead)) return true;
        }
        return avoidLava.isEnabled() && lavaAt(level, ahead);
    }

    private static boolean fluidBelow(Level level, AABB box) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x = (int) Math.floor((box.minX + box.maxX) / 2);
        int z = (int) Math.floor((box.minZ + box.maxZ) / 2);
        for (int y = (int) Math.floor(box.minY); y > box.minY - 8; y--) {
            pos.set(x, y, z);
            if (level.getFluidState(pos).is(FluidTags.WATER)) return true;
        }
        return false;
    }

    private static boolean lavaAt(Level level, AABB box) {
        int minX = (int) Math.floor(box.minX), maxX = (int) Math.floor(box.maxX);
        int minZ = (int) Math.floor(box.minZ), maxZ = (int) Math.floor(box.maxZ);
        int minY = (int) Math.floor(box.minY) - 2, maxY = (int) Math.floor(box.minY);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE) || state.is(Blocks.MAGMA_BLOCK)) return true;
                }
            }
        }
        return false;
    }

    private static Input keysFor(LocalPlayer player, Input input, double wantX, double wantZ) {
        double yaw = Math.toRadians(RotationProcess.get().getMovementYaw(player.getYRot()));
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        int bestForward = 0, bestStrafe = 0;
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
        return new Input(bestForward > 0, bestForward < 0, bestStrafe > 0, bestStrafe < 0, input.jump(), input.shift(), input.sprint());
    }
}
