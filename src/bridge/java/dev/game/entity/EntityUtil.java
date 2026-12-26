package dev.game.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class EntityUtil {

    private EntityUtil() {}

    public static boolean isAlive(Entity entity) {
        return entity instanceof LivingEntity living && living.isAlive() && living.getHealth() > 0;
    }

    public static boolean isTargetable(Entity entity, boolean players, boolean hostiles, boolean passives) {
        LocalPlayer self = Minecraft.getInstance().player;
        if (self == null || entity == self || !isAlive(entity)) return false;
        if (!TargetFilter.allowed(entity)) return false;

        if (entity instanceof ArmorStand) return false;
        if (entity instanceof Player player) {
            return players && !player.isSpectator() && !player.isCreative();
        }
        if (entity instanceof Enemy) {
            return hostiles;
        }
        return passives;
    }

    public static double distanceToBox(Vec3 from, AABB box) {
        double x = Mth.clamp(from.x, box.minX, box.maxX);
        double y = Mth.clamp(from.y, box.minY, box.maxY);
        double z = Mth.clamp(from.z, box.minZ, box.maxZ);
        return from.distanceTo(new Vec3(x, y, z));
    }
}
