package dev.features.pizza.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class CherryAim {
    private CherryAim() {
    }

    public static Vec3 head(CherryPlayers.Rig rig) {
        return rig.feet.add(0, rig.top + 0.2, 0);
    }

    public static Vec3 body(CherryPlayers.Rig rig) {
        return rig.feet.add(0, rig.top * 0.62, 0);
    }

    public static boolean visible(Vec3 point) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return false;
        Vec3 eye = player.getEyePosition();
        HitResult hit = mc.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(eye) >= point.distanceToSqr(eye) - 0.01;
    }

    public static double wallThickness(Vec3 point) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return Double.MAX_VALUE;
        Vec3 eye = player.getEyePosition();
        Vec3 diff = point.subtract(eye);
        double length = diff.length();
        double step = 0.05;
        double inside = 0;
        for (double d = 0; d < length; d += step) {
            Vec3 at = eye.add(diff.scale(d / length));
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(at);
            net.minecraft.world.level.block.state.BlockState state = mc.level.getBlockState(pos);
            if (state.isAir()) continue;
            net.minecraft.world.phys.shapes.VoxelShape shape = state.getCollisionShape(mc.level, pos);
            if (shape.isEmpty()) continue;
            Vec3 local = at.subtract(pos.getX(), pos.getY(), pos.getZ());
            for (AABB box : shape.toAabbs()) {
                if (box.contains(local)) {
                    inside += step;
                    break;
                }
            }
        }
        return inside;
    }

    public static boolean shootable(Vec3 point, double wallbang) {
        if (visible(point)) return true;
        return wallbang > 0 && wallThickness(point) <= wallbang;
    }

    public static float[] angles(Vec3 point) {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 diff = point.subtract(player.getEyePosition());
        double flat = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
        float yaw = (float) Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90;
        float pitch = (float) -Math.toDegrees(Math.atan2(diff.y, flat));
        return new float[] { yaw, pitch };
    }

    public static float angleTo(Vec3 point) {
        LocalPlayer player = Minecraft.getInstance().player;
        float[] to = angles(point);
        float dy = Mth.wrapDegrees(to[0] - player.getYRot());
        float dp = to[1] - player.getXRot();
        return (float) Math.sqrt(dy * dy + dp * dp);
    }

    public static CherryPlayers.@Nullable Rig target(float fov, double range, boolean head, boolean throughWalls) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        CherryPlayers.Rig best = null;
        float bestAngle = fov;
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate) continue;
            Vec3 point = head ? head(rig) : body(rig);
            if (point.distanceTo(player.getEyePosition()) > range) continue;
            float angle = angleTo(point);
            if (angle > bestAngle) continue;
            if (!throughWalls && !visible(point)) continue;
            bestAngle = angle;
            best = rig;
        }
        return best;
    }

    public static CherryPlayers.@Nullable Rig underCrosshair(double range) {
        return underCrosshair(range, 0);
    }

    public static CherryPlayers.@Nullable Rig underCrosshair(double range, double wallbang) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return null;
        return along(player.getEyePosition(), player.getViewVector(1), range, wallbang);
    }

    public static CherryPlayers.@Nullable Rig along(Vec3 eye, Vec3 direction, double range, double wallbang) {
        if (Minecraft.getInstance().player == null) return null;
        Vec3 end = eye.add(direction.normalize().scale(range));
        CherryPlayers.Rig best = null;
        double bestDistance = Double.MAX_VALUE;
        for (CherryPlayers.Rig rig : CherryPlayers.get().rigs()) {
            if (!rig.alive || rig.teammate) continue;
            AABB box = rig.box();
            Optional<Vec3> hit = box.clip(eye, end);
            if (hit.isEmpty()) continue;
            double distance = hit.get().distanceToSqr(eye);
            if (distance < bestDistance && shootable(hit.get(), wallbang)) {
                bestDistance = distance;
                best = rig;
            }
        }
        return best;
    }
}
