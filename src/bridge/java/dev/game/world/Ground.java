package dev.game.world;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class Ground {
    private Ground() {
    }

    public static boolean underFeet(double ahead, double inset) {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 motion = player.getDeltaMovement();
        AABB feet = player.getBoundingBox()
            .move(motion.x * ahead, 0, motion.z * ahead)
            .deflate(inset, 0, inset);
        AABB probe = new AABB(feet.minX, feet.minY - 0.6, feet.minZ, feet.maxX, feet.minY - 0.001, feet.maxZ);
        return !Minecraft.getInstance().level.noCollision(player, probe);
    }

    public static double distanceDown(double limit) {
        LocalPlayer player = Minecraft.getInstance().player;
        AABB box = player.getBoundingBox();
        for (double d = 0; d <= limit; d += 0.25) {
            if (!Minecraft.getInstance().level.noCollision(player, box.move(0, -d - 0.05, 0))) return d;
        }
        return Double.MAX_VALUE;
    }
}
