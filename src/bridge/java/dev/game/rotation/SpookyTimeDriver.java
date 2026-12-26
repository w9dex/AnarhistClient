package dev.game.rotation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public final class SpookyTimeDriver implements RotationDriver {
    private final Minecraft mc = Minecraft.getInstance();

    private float impulse;
    private float heldYaw, heldPitch;
    private long attackTime, holdMs;
    private float fadeDelay, fadeMs;
    private long onBoxSince;
    private float fade;
    private float velYaw, velPitch;
    private long rollTime, rollEvery;
    private float topSpeed, angleScale, accel, pitchCoupling, deadZone;
    private long startTime;
    private float heightShare, offsetX, offsetZ;
    private boolean hitTick;

    private static float rand(float min, float max) {
        return min + ThreadLocalRandom.current().nextFloat() * (max - min);
    }

    private static float randMid(float min, float max) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return min + (max - min) * (r.nextFloat() + r.nextFloat()) / 2;
    }

    private void rollCharge(LocalPlayer player) {
        float chargeMs = player.getCurrentItemAttackStrengthDelay() * 50f;
        holdMs = (long) (chargeMs * Mth.lerp((float) Math.pow(rand(0, 1), 1.5), 0.08f, 0.32f));
        fadeDelay = chargeMs * rand(0.25f, 0.5f);
        fadeMs = chargeMs * rand(0.3f, 0.6f);
    }

    public void reset() {
        impulse = 0;
        heldYaw = heldPitch = 0;
        attackTime = holdMs = 0;
        fadeDelay = fadeMs = 0;
        velYaw = velPitch = 0;
        startTime = rollTime = rollEvery = 0;
        onBoxSince = 0;
        fade = 0;
        heightShare = 0;
        offsetX = offsetZ = 0;
        hitTick = false;
    }

    public Rotation update(LivingEntity target, Rotation current, boolean canAttack, float range) {
        LocalPlayer player = mc.player;
        long now = System.currentTimeMillis();
        if (startTime == 0) startTime = now;
        if (heightShare == 0) {
            heightShare = rand(0.5f, 0.75f);
            rollCharge(player);
        }
        if (now - rollTime > rollEvery) {
            rollTime = now;
            rollEvery = (long) rand(25, 50);
            topSpeed = rand(142, 200);
            angleScale = rand(34, 54);
            accel = rand(7, 14);
            pitchCoupling = rand(0.04f, 0.12f) * (ThreadLocalRandom.current().nextBoolean() ? 1 : -1);
            deadZone = rand(0.4f, 0.9f);
        }

        Vec3 eyes = player.getEyePosition();
        double height = target.getBbHeight();
        Vec3 point = target.position().add(offsetX, Mth.clamp(height * heightShare, 0.1, Math.max(0.1, height - 0.1)), offsetZ);
        Vec3 dir = point.subtract(eyes).normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float pitch = (float) Mth.clamp(-Math.toDegrees(Math.atan2(dir.y, Math.hypot(dir.x, dir.z))), -90, 90);

        if (canAttack && distanceToBox(eyes, target.getBoundingBox()) < range) {
            impulse = rand(1.9f, 2.3f);
            attackTime = now;
            rollCharge(player);
            heightShare = rand(0.5f, 0.75f);
            offsetX = rand(-0.08f, 0.08f);
            offsetZ = rand(-0.08f, 0.08f);
        }

        hitTick = false;
        if (impulse > rand(0.43f, 0.75f)) {
            hitTick = true;
            impulse = rand(0.13f, 0.25f);
        }
        if (hitTick) {
            heldYaw = yaw;
            heldPitch = pitch;
        } else if (now - attackTime < holdMs) {
            yaw = heldYaw;
            pitch = heldPitch;
        }

        Vec3 look = current.direction();
        boolean onBox = target.getBoundingBox().clip(eyes, eyes.add(look.scale(range + 1))).isPresent()
                || target.getBoundingBox().contains(eyes);
        if (onBox) {
            if (onBoxSince == 0) onBoxSince = now;
        } else {
            onBoxSince = 0;
        }
        float ramp = Mth.clamp(((onBoxSince == 0 ? 0 : now - onBoxSince) - fadeDelay) / Math.max(1, fadeMs), 0, 1);
        if (ramp >= fade) fade = ramp;
        else fade += (ramp - fade) * 4;

        touching = player.getBoundingBox().intersects(target.getBoundingBox());
        return new Rotation(yaw, pitch);
    }

    private boolean touching;

    private static int swingTicks(LocalPlayer player) {
        net.minecraft.world.entity.LivingEntity.SwingState swing = ((dev.mixin.entity.LivingEntitySwingAccessor) player).ruhtles$getSwingState();
        return swing.isSwinging() ? Math.max(0, ((dev.mixin.entity.SwingStateAccessor) swing).ruhtles$getTicks()) : 0;
    }

    private static double distanceToBox(Vec3 eyes, AABB box) {
        double dx = Math.max(Math.max(box.minX - eyes.x, eyes.x - box.maxX), 0);
        double dy = Math.max(Math.max(box.minY - eyes.y, eyes.y - box.maxY), 0);
        double dz = Math.max(Math.max(box.minZ - eyes.z, eyes.z - box.maxZ), 0);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override
    public Rotation next(RotationContext ctx) {
        LocalPlayer player = ctx.player();
        long now = System.currentTimeMillis();
        if (startTime == 0) startTime = now;
        if (topSpeed == 0) {
            topSpeed = rand(142, 200);
            angleScale = rand(34, 54);
            accel = rand(7, 14);
            deadZone = rand(0.4f, 0.9f);
        }
        Rotation current = ctx.current();
        Rotation goal = ctx.target();
        boolean hit = hitTick && !ctx.returning();
        float useFade = ctx.returning() ? 0 : fade;

        float dYaw = Mth.wrapDegrees(goal.yaw() - current.yaw());
        float dPitch = goal.pitch() - current.pitch();
        float dist = (float) Math.hypot(dYaw, dPitch);

        float speed = topSpeed
                * Mth.clamp(dist / angleScale, 0, 1)
                * Mth.lerp(Mth.clamp((now - startTime) / 220f, 0, 1), 0.78f, 1)
                * (1 - Mth.clamp(useFade, 0, 1))
                * (hit ? 1.25f : 1)
                * (swingTicks(player) > rand(0.2f, 0.4f) ? 0.8f : 1);
        float maxChange = accel * (hit ? 4 : 1);

        velYaw += Mth.clamp(speed * (dist < 0.001f ? 0 : dYaw / dist) * 1.25f / (touching && !ctx.returning() ? 2 : 1) - velYaw,
                -maxChange * 1.2f, maxChange * 1.2f);
        velPitch += Mth.clamp(speed * (dist < 0.001f ? 0 : dPitch / dist) + velYaw * pitchCoupling - velPitch,
                -maxChange * 0.68f, maxChange * 0.68f);
        velYaw = Mth.clamp(velYaw, -Math.abs(dYaw), Math.abs(dYaw));
        float couple = Math.abs(velYaw * pitchCoupling);
        velPitch = Mth.clamp(velPitch, -Math.abs(dPitch) - couple, Math.abs(dPitch) + couple);
        if (dist < deadZone) velYaw = velPitch = 0;

        float gcd = (float) Rotation.gcdFactor();
        float yawCap = Math.min(Math.abs(velYaw), Math.max(gcd, Math.abs(dYaw) / Math.max(1, randMid(1, 1.5f))));
        float pitchCap = Math.min(Math.abs(velPitch), Math.max(gcd, Math.abs(dPitch) / Math.max(1, randMid(2.5f, 4))));

        float stepYaw = Mth.clamp(dYaw, -yawCap, yawCap);
        float stepPitch = Mth.clamp(dPitch, -pitchCap, pitchCap);
        return new Rotation(current.yaw() + stepYaw, Mth.clamp(current.pitch() + stepPitch, -90, 90));
    }
}
