package dev.gfx.world;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

public final class BodyPose {
    public final Vec3 origin;
    public final Vec3 right;
    public final Vec3 up;
    public final Vec3 forward;
    public final float scale;

    public final Vec3 headTop;
    public final Vec3 neck;
    public final Vec3 pelvis;
    public final Vec3 leftShoulder;
    public final Vec3 rightShoulder;
    public final Vec3 leftHand;
    public final Vec3 rightHand;
    public final Vec3 leftHip;
    public final Vec3 rightHip;
    public final Vec3 leftFoot;
    public final Vec3 rightFoot;
    public final Vec3 back;
    public final Vec3 lowerBack;
    public final double headHeight;
    public final double headScale;
    public final boolean character;

    private final boolean sneak;

    private BodyPose(LivingEntity entity, float partial) {
        scale = entity.getScale();
        float pitch = entity.getViewXRot(partial);
        boolean gliding = entity.isFallFlying();
        float yawDegrees = gliding ? entity.getViewYRot(partial) : Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        float yaw = (float) Math.toRadians(yawDegrees);
        Vec3 flatForward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));

        double tilt = 0;
        Vec3 feet = entity.getPosition(partial);
        double shift = 0;
        if (gliding) {
            float ticks = entity.getFallFlyingTicks() + partial;
            float glide = Mth.clamp(ticks * ticks / 100f, 0, 1);
            tilt = glide * (90 + pitch);
        } else {
            float swim = entity.getSwimAmount(partial);
            if (swim > 0) {
                tilt = Mth.lerp(swim, 0, entity.isInWater() ? 90 + pitch : 90);
                if (entity.isVisuallySwimming()) shift = 1;
            }
        }
        double t = Math.toRadians(tilt);
        up = new Vec3(0, 1, 0).scale(Math.cos(t)).add(flatForward.scale(Math.sin(t)));
        forward = flatForward.scale(Math.cos(t)).subtract(new Vec3(0, 1, 0).scale(Math.sin(t)));
        origin = feet.subtract(up.scale(shift * scale));

        sneak = entity.getPose() == Pose.CROUCHING;
        double drop = sneak ? 0.2 : 0;

        float walk = entity.walkAnimation.position(partial);
        float amount = Math.min(1, entity.walkAnimation.speed(partial));
        double swing = gliding ? 0 : 1;
        double rightArm = Math.cos(walk * 0.6662 + Math.PI) * 2 * amount * 0.5 * swing;
        double leftArm = Math.cos(walk * 0.6662) * 2 * amount * 0.5 * swing;
        double rightLeg = Math.cos(walk * 0.6662) * 1.4 * amount * swing;
        double leftLeg = Math.cos(walk * 0.6662 + Math.PI) * 1.4 * amount * swing;

        dev.features.characters.CharacterAnchors.Snapshot c = dev.features.characters.CharacterAnchors.current(entity.getId());
        character = c != null;
        if (c != null) {
            pelvis = at(c.pelvis());
            neck = at(c.neck());
            headTop = at(c.headTop());
            rightShoulder = at(c.rightShoulder());
            leftShoulder = at(c.leftShoulder());
            rightHand = at(c.rightHand());
            leftHand = at(c.leftHand());
            rightHip = at(c.rightHip());
            leftHip = at(c.leftHip());
            rightFoot = at(c.rightFoot());
            leftFoot = at(c.leftFoot());
            back = at(c.back());
            lowerBack = at(c.lowerBack());
            headHeight = c.headHeight();
            headScale = c.headScale();
            return;
        }
        pelvis = point(0, 0.75 - drop, sneak ? -0.1 : 0);
        neck = point(0, 1.5 - drop, sneak ? 0.15 : 0);
        headTop = point(0, 2.0 - drop, sneak ? 0.2 : 0);
        rightShoulder = point(0.3125, 1.375 - drop, sneak ? 0.12 : 0);
        leftShoulder = point(-0.3125, 1.375 - drop, sneak ? 0.12 : 0);
        rightHand = limb(rightShoulder, 0.625 * scale, rightArm);
        leftHand = limb(leftShoulder, 0.625 * scale, leftArm);
        rightHip = point(0.125, 0.75 - drop, sneak ? -0.1 : 0);
        leftHip = point(-0.125, 0.75 - drop, sneak ? -0.1 : 0);
        rightFoot = limb(rightHip, (0.75 - drop) * scale, rightLeg);
        leftFoot = limb(leftHip, (0.75 - drop) * scale, leftLeg);
        back = point(0, 1.40625 - drop, sneak ? 0.0 : -0.117);
        lowerBack = point(0, 0.703 - drop, sneak ? -0.25 : -0.117);
        headHeight = 0.46875;
        headScale = 1;
    }

    private Vec3 at(Vec3 local) {
        return point(local.x, local.y, local.z);
    }

    public static BodyPose of(LivingEntity entity, float partial) {
        return new BodyPose(entity, partial);
    }

    public Vec3 point(double side, double height, double ahead) {
        return origin.add(right.scale(side * scale)).add(up.scale(height * scale)).add(forward.scale(ahead * scale));
    }

    public boolean sneaking() {
        return sneak;
    }

    private Vec3 limb(Vec3 joint, double length, double angle) {
        return joint.add(up.scale(-Math.cos(angle) * length)).add(forward.scale(-Math.sin(angle) * length));
    }
}
