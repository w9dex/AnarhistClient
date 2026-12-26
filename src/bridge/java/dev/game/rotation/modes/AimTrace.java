package dev.game.rotation.modes;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public final class AimTrace {

    private static final float TO_RAD = 0.017453292F;

    private AimTrace() {
    }

    public static Vec3 getVectorForRotation(float pitch, float yaw) {
        float pitchRad = pitch * TO_RAD;
        float yawRad = -yaw * TO_RAD;

        float cosYaw = Mth.cos(yawRad);
        float sinYaw = Mth.sin(yawRad);
        float cosPitch = Mth.cos(pitchRad);
        float sinPitch = Mth.sin(pitchRad);

        return new Vec3(sinYaw * cosPitch, -sinPitch, cosYaw * cosPitch);
    }

    public static boolean rayTraceEntity(float yaw, float pitch, double distance, Entity entity, boolean ignoreBlocks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || entity == null) return false;
        if (!entity.isAlive() || entity == player) return false;
        if (distance <= 0.0) return false;

        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = getVectorForRotation(pitch, yaw);
        Vec3 endPos = eyePos.add(lookVec.scale(distance));

        AABB targetBox = entity.getBoundingBox();

        double hitDistance;
        Vec3 hitPoint;

        if (targetBox.contains(eyePos)) {
            hitDistance = 0.0;
            hitPoint = eyePos;
        } else {
            Optional<Vec3> hit = targetBox.clip(eyePos, endPos);
            if (hit.isEmpty()) {
                return false;
            }
            hitPoint = hit.get();
            hitDistance = eyePos.distanceTo(hitPoint);
        }

        if (hitDistance > distance) {
            return false;
        }

        if (!ignoreBlocks && hitDistance > 0.0) {
            HitResult blockHit = mc.level.clip(new ClipContext(eyePos, hitPoint, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
                double blockDist = eyePos.distanceTo(blockHit.getLocation());
                if (blockDist < hitDistance) {
                    return false;
                }
            }
        }

        return true;
    }

    public static boolean rayTraceEntity(float yaw, float pitch, double distance, Entity entity) {
        return rayTraceEntity(yaw, pitch, distance, entity, false);
    }

    public static double getStrictDistance(Entity entity) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (entity == null || player == null) return Double.MAX_VALUE;
        Vec3 eyes = player.getEyePosition();
        AABB box = entity.getBoundingBox();
        Vec3 closest = new Vec3(Mth.clamp(eyes.x, box.minX, box.maxX), Mth.clamp(eyes.y, box.minY, box.maxY), Mth.clamp(eyes.z, box.minZ, box.maxZ));
        return closest.subtract(eyes).length();
    }

    public static boolean validDistance(Entity entity, float distance) {
        return getStrictDistance(entity) < distance;
    }

    public static Vec3 getOldPositionVector(LivingEntity target) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (target == null || player == null || mc.level == null) return Vec3.ZERO;

        float tickDelta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

        double targetX = Mth.lerp(tickDelta, target.xOld, target.getX());
        double targetZ = Mth.lerp(tickDelta, target.zOld, target.getZ());

        Vec3 cameraPos = player.getEyePosition();
        double dx = targetX - cameraPos.x;
        double dz = targetZ - cameraPos.z;
        double distXZ = Math.hypot(dx, dz);

        double playerGroundY = getGroundY(player);
        double targetGroundY = getGroundY(target);

        double baseTargetY = targetGroundY + target.getBbHeight() * 0.45;
        double standingEyeHeight = player.getEyeHeight();
        double baseCameraY = playerGroundY + standingEyeHeight;

        double basePitch = -Math.toDegrees(Math.atan2(baseTargetY - baseCameraY, distXZ));

        double pitchRad = Math.toRadians(-basePitch);
        double gazeY = cameraPos.y + distXZ * Math.tan(pitchRad);

        AABB box = target.getBoundingBox();
        double finalTargetY = Mth.clamp(gazeY, box.minY + 0.15, box.maxY - 0.15);

        return new Vec3(dx, finalTargetY - cameraPos.y, dz);
    }

    public static double getGroundY(LivingEntity entity) {
        if (entity.onGround()) {
            return entity.getY();
        }

        Vec3 start = entity.position();
        Vec3 end = start.subtract(0, 3.0, 0);

        BlockHitResult hit = Minecraft.getInstance().level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));

        if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y;
        }
        return entity.getY();
    }
}
