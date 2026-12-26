package dev.game.rotation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public record Rotation(float yaw, float pitch) {

    public static final Rotation ZERO = new Rotation(0, 0);

    public static Rotation fromPlayer(LocalPlayer player) {
        return new Rotation(player.getYRot(), player.getXRot());
    }

    public float deltaYaw(Rotation to) {
        return Mth.wrapDegrees(to.yaw - this.yaw);
    }

    public float deltaPitch(Rotation to) {
        return to.pitch - this.pitch;
    }

    public float distanceTo(Rotation other) {
        float dYaw = deltaYaw(other);
        float dPitch = deltaPitch(other);
        return (float) Math.sqrt(dYaw * dYaw + dPitch * dPitch);
    }

    public Vec3 direction() {
        return Entity.calculateViewVector(pitch, yaw);
    }

    public Rotation wrapped() {
        return new Rotation(Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90, 90));
    }

    public Rotation lerp(Rotation target, float yawFactor, float pitchFactor) {
        float newYaw = this.yaw + deltaYaw(target) * yawFactor;
        float newPitch = this.pitch + deltaPitch(target) * pitchFactor;
        return new Rotation(newYaw, Mth.clamp(newPitch, -90, 90));
    }

    public Rotation stepToward(Rotation target, float maxYawStep, float maxPitchStep) {
        float dYaw = Mth.clamp(deltaYaw(target), -maxYawStep, maxYawStep);
        float dPitch = Mth.clamp(deltaPitch(target), -maxPitchStep, maxPitchStep);
        return new Rotation(this.yaw + dYaw, Mth.clamp(this.pitch + dPitch, -90, 90));
    }

    public Rotation applyGcd(Rotation previous) {
        double gcd = gcdFactor();
        if (gcd < 1e-6) return this;
        float fixedYaw = previous.yaw + (float) (Math.round(Mth.wrapDegrees(this.yaw - previous.yaw) / gcd) * gcd);
        float fixedPitch = previous.pitch + (float) (Math.round((this.pitch - previous.pitch) / gcd) * gcd);
        return new Rotation(fixedYaw, Mth.clamp(fixedPitch, -90, 90));
    }

    public static Rotation interpolated(Rotation prev, Rotation curr, float partialTicks) {
        return new Rotation(
                prev.yaw + Mth.wrapDegrees(curr.yaw - prev.yaw) * partialTicks,
                prev.pitch + (curr.pitch - prev.pitch) * partialTicks
        );
    }

    public static double gcdFactor() {
        Minecraft mc = Minecraft.getInstance();
        double f = mc.options.sensitivity().get() * 0.6 + 0.2;
        double base = f * f * f;
        boolean scoping = mc.player != null && mc.options.getCameraType().isFirstPerson() && mc.player.isScoping();
        return (scoping ? base : base * 8.0) * 0.15;
    }
}
