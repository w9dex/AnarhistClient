package dev.game.world;

import dev.game.rotation.Rotation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.function.Predicate;

public final class RayTraceUtil {

    private static final double PICK_MARGIN = 0.0;

    private RayTraceUtil() {}

    public static Entity raytrace(LocalPlayer player, Rotation rotation, double reach, Predicate<Entity> filter) {
        Vec3 start = player.getEyePosition();
        Vec3 dir = rotation.direction();
        Vec3 end = start.add(dir.scale(reach));
        AABB search = player.getBoundingBox().expandTowards(dir.scale(reach)).inflate(1.0);

        Entity best = null;
        double bestSq = reach * reach;
        for (Entity entity : player.level().getEntities(player, search, filter)) {
            AABB box = entity.getBoundingBox().inflate(PICK_MARGIN);
            if (box.contains(start)) return entity;

            Optional<Vec3> hit = box.clip(start, end);
            if (hit.isPresent()) {
                double sq = start.distanceToSqr(hit.get());
                if (sq < bestSq) {
                    bestSq = sq;
                    best = entity;
                }
            }
        }
        return best;
    }

    private static final double WALL_MARGIN = 0.05;

    public static boolean canSee(LocalPlayer player, Vec3 point) {
        Vec3 eyes = player.getEyePosition();
        Vec3 line = point.subtract(eyes);
        double length = line.length();
        if (length < 1.0e-4) return true;
        Vec3 past = eyes.add(line.scale((length + 0.5) / length));
        BlockHitResult hit = player.level().clip(new ClipContext(
                eyes, past, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.MISS) return true;
        return hit.getLocation().distanceTo(eyes) > length + WALL_MARGIN;
    }
}
