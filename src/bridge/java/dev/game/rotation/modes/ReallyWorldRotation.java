package dev.game.rotation.modes;

import dev.game.rotation.Rotation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class ReallyWorldRotation {

    private float currentYaw = 0.0F;
    private float currentPitch = 0.0F;
    private boolean initialized = false;

    public AimStep update(LivingEntity target) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || target == null) return null;

        Vec3 vec = target.position().add(0, Mth.clamp(player.getEyePosition().y - target.getY(), 0, 1), 0).subtract(player.getEyePosition()).normalize();

        float rawYaw = (float) Math.toDegrees(Math.atan2(-vec.x, vec.z));
        float rawPitch = (float) Mth.clamp(-Math.atan2(vec.y, Math.hypot(vec.x, vec.z)) * (180.0 / Math.PI), -90F, 90F);

        float finalYaw = rawYaw + AimMath.randomCos(1, 2, 30);
        float finalPitch = Mth.clamp(rawPitch, -90.0F, 90.0F) + AimMath.randomSin(1, 2, 50);

        float lastSpeedL = 80;

        return AimStep.dynamicReturn(new Rotation(finalYaw + AimMath.randomGaussian(-1, 1), finalPitch),
                lastSpeedL, lastSpeedL, 1, 40, 1, 40);
    }

    public void reset() {
        initialized = false;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            currentYaw = player.getYRot();
            currentPitch = player.getXRot();
        } else {
            currentYaw = 0.0F;
            currentPitch = 0.0F;
        }
    }
}
