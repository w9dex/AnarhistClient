package dev.features.combat.aura.neural;

import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class NeuralMc {

    private NeuralMc() {
    }

    public static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static Rotation look() {
        Minecraft mc = mc();
        RotationProcess p = RotationProcess.get();
        if (p.isRotating()) return p.getServerRotation();
        return mc.player == null ? Rotation.ZERO : Rotation.fromPlayer(mc.player);
    }

    public static float yaw() {
        return look().yaw();
    }

    public static float pitch() {
        return look().pitch();
    }

    public static float cameraYaw() {
        return mc().player == null ? 0F : mc().player.getYRot();
    }

    public static float cameraPitch() {
        return mc().player == null ? 0F : mc().player.getXRot();
    }

    public static boolean rotating() {
        return RotationProcess.get().isRotating();
    }

    public static boolean freeLook() {
        var m = dev.boot.Ruhtles.MODULES;
        if (m == null) return false;
        var fl = m.get(dev.features.player.FreeLook.class);
        var fc = m.get(dev.features.player.FreeCam.class);
        return fl != null && fl.isEnabled() || fc != null && fc.isEnabled();
    }

    public static float sensitivity() {
        return mc().options.sensitivity().get().floatValue();
    }

    public static float gcdValue() {
        return (float) Rotation.gcdFactor();
    }

    public static float applyGCD(float target, float current) {
        float g = gcdValue();
        if (g < 1e-6F) return target;
        return current + Math.round((target - current) / g) * g;
    }

    public static Vec3 lookVec(float yaw, float pitch) {
        float f = pitch * Mth.DEG_TO_RAD;
        float g = -yaw * Mth.DEG_TO_RAD;
        float h = Mth.cos(g), i = Mth.sin(g), j = Mth.cos(f), k = Mth.sin(f);
        return new Vec3(i * j, -k, h * j);
    }

    public static boolean rayTraceEntity(float yaw, float pitch, double distance, Entity entity) {
        return rayTraceBox(yaw, pitch, distance, entity, 0.0);
    }

    public static boolean rayTraceBox(float yaw, float pitch, double distance, Entity entity, double shrink) {
        Minecraft mc = mc();
        if (mc.player == null || entity == null || !entity.isAlive() || entity == mc.player) return false;
        Vec3 eyes = mc.player.getEyePosition();
        AABB box = entity.getBoundingBox();
        if (box.contains(eyes)) return true;
        if (shrink > 0) box = box.deflate(shrink);
        Vec3 end = eyes.add(lookVec(yaw, pitch).scale(distance));
        var hit = box.clip(eyes, end);
        return hit.isPresent() && eyes.distanceTo(hit.get()) <= distance;
    }

    public static Vec3 nearestPoint(LivingEntity e) {
        Vec3 p = mc().player.getEyePosition();
        AABB b = e.getBoundingBox();
        return new Vec3(Mth.clamp(p.x, b.minX, b.maxX), Mth.clamp(p.y, b.minY, b.maxY), Mth.clamp(p.z, b.minZ, b.maxZ));
    }

    public static double strictDistance(LivingEntity e) {
        if (e == null || mc().player == null) return Double.MAX_VALUE;
        return nearestPoint(e).distanceTo(mc().player.getEyePosition());
    }

    public static void chat(String s) {
        Minecraft mc = mc();
        mc.execute(() -> {
            if (mc.player != null) dev.game.ChatUtil.info(s);
        });
    }
}
