package dev.game.rotation;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RotationUtil {

    private RotationUtil() {}

    public static Rotation toLocation(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));
        return new Rotation(Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90f, 90f));
    }

    public static Vec3 closestPoint(Vec3 from, AABB box) {
        return new Vec3(
                Mth.clamp(from.x, box.minX, box.maxX),
                Mth.clamp(from.y, box.minY, box.maxY),
                Mth.clamp(from.z, box.minZ, box.maxZ)
        );
    }

    public static Vec3 aimPoint(Vec3 from, AABB box) {
        double insetX = box.getXsize() * 0.3;
        double insetY = box.getYsize() * 0.2;
        double insetZ = box.getZsize() * 0.3;
        return closestPoint(from, box.deflate(insetX, insetY, insetZ));
    }

    public static Rotation toEntity(LocalPlayer player, Entity target) {
        Vec3 eyes = player.getEyePosition();
        return toLocation(eyes, aimPoint(eyes, target.getBoundingBox()));
    }
}
