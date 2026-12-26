package dev.game.rotation.modes;

import dev.game.rotation.Rotation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class MatrixRotation {

    private final AimAnimation interB = new AimAnimation();
    private final AimAnimation interA = new AimAnimation();

    public AimStep update(LivingEntity target, AimContext ctx) {
        if (target == null) return null;

        Vec3 vec = AimTrace.getOldPositionVector(target);
        float rawYaw = (float) Math.toDegrees(Math.atan2(-vec.x, vec.z));
        float rawPitch = (float) Mth.clamp(-Math.atan2(vec.y, Math.hypot(vec.x, vec.z)) * (180.0 / Math.PI), -90F, 90F);

        float finalYaw = rawYaw;
        float finalPitch = Mth.clamp(rawPitch, -90.0F, 90.0F);

        float lastSpeedL = 90;

        Rotation sent = ctx.serverRotation();
        if (AimTrace.rayTraceEntity(sent.yaw(), sent.pitch(), 50, target)) {
            lastSpeedL = 0;
        }

        interB.update();
        interB.run(lastSpeedL, 0.3F, AimAnimation.CUBIC_OUT);

        float gsfff = AimMath.randomGaussian(-15, 15);

        interA.update();

        interA.run(gsfff, 0.5F, AimAnimation.BOUNCE_OUT);

        float randomYaw = interA.get();

        float speed = interB.get();
        return AimStep.dynamicReturn(new Rotation(finalYaw + randomYaw, finalPitch + randomYaw),
                speed, interB.get(), 1, 40, 1, 40);
    }

    public void reset() {
    }
}
