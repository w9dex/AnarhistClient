package dev.game.world;

import dev.game.rotation.Rotation;
import dev.game.rotation.RotationDriver;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationRequest;
import dev.game.rotation.RotationUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public final class BlockAim {
    private BlockAim() {
    }

    public static @Nullable Vec3 visiblePoint(BlockPos pos, double range) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        BlockState state = mc.level.getBlockState(pos);
        VoxelShape shape = state.getShape(mc.level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        Vec3 eyes = player.getEyePosition();
        Vec3 c = box.getCenter();
        Vec3[] points = {
            c,
            new Vec3(c.x, box.maxY - 0.05, c.z),
            new Vec3(box.minX + 0.05, c.y, c.z), new Vec3(box.maxX - 0.05, c.y, c.z),
            new Vec3(c.x, c.y, box.minZ + 0.05), new Vec3(c.x, c.y, box.maxZ - 0.05),
            new Vec3(c.x, box.minY + 0.05, c.z)
        };
        for (Vec3 point : points) {
            if (eyes.distanceTo(point) > range - 0.05) continue;
            Vec3 end = eyes.add(point.subtract(eyes).normalize().scale(range));
            BlockHitResult hit = mc.level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) return point;
        }
        return null;
    }

    public static @Nullable Vec3 visibleTop(BlockPos pos, double range) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        BlockState state = mc.level.getBlockState(pos);
        VoxelShape shape = state.getShape(mc.level, pos);
        AABB box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        Vec3 eyes = player.getEyePosition();
        if (eyes.y <= box.maxY) return null;
        Vec3 point = new Vec3(box.getCenter().x, box.maxY - 0.01, box.getCenter().z);
        if (eyes.distanceTo(point) > range - 0.05) return null;
        Vec3 end = eyes.add(point.subtract(eyes).normalize().scale(range));
        BlockHitResult hit = mc.level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) && hit.getDirection() == net.minecraft.core.Direction.UP ? point : null;
    }

    public static void aim(Vec3 point, int priority, float speed) {
        aim(point, priority, speed, Math.max(8, speed * 0.6f));
    }

    public static void aim(Vec3 point, int priority, float inSpeed, float outSpeed) {
        LocalPlayer player = Minecraft.getInstance().player;
        aimRotation(RotationUtil.toLocation(player.getEyePosition(), point), priority, inSpeed, outSpeed);
    }

    public static void aimRotation(Rotation rotation, int priority, float inSpeed, float outSpeed) {
        new RotationRequest(rotation)
            .priority(priority)
            .silent(true)
            .speed(inSpeed, inSpeed)
            .driver(RotationDriver.smooth(inSpeed, inSpeed * 0.85f, Math.max(2.5f, inSpeed * 0.18f), 0.45f))
            .timeout(5)
            .returnDriver(RotationDriver.smooth(outSpeed, outSpeed * 0.8f, Math.max(1.2f, outSpeed * 0.22f), 0.3f))
            .submit();
    }

    public static @Nullable BlockHitResult serverHit(double range) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        RotationProcess process = RotationProcess.get();
        Rotation look = process.isRotating() ? process.getServerRotation() : Rotation.fromPlayer(player);
        Vec3 eyes = player.getEyePosition();
        Vec3 end = eyes.add(look.direction().scale(range));
        BlockHitResult hit = mc.level.clip(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }
}
