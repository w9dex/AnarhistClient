package dev.features.combat;

import dev.game.combat.AttackUtil;
import dev.features.combat.aura.AttackAura;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationUtil;
import dev.game.entity.EntityUtil;
import dev.game.world.RayTraceUtil;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class AimAssist extends Module {
    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "What it helps aiming at", List.of("Players", "Mobs", "Animals"), "Players"));
    private final NumberSetting range = add(new NumberSetting("Range", "How far a target may be", 4.5, 2, 8, 0.1));
    private final NumberSetting fov = add(new NumberSetting("FOV", "How far from the crosshair a target is picked up, in degrees", 60, 10, 180, 1));
    private final NumberSetting speed = add(new NumberSetting("Speed", "How fast the pull is", 5, 0.5, 20, 0.1));
    private final NumberSetting vertical = add(new NumberSetting("Vertical", "How much of the pull goes up and down", 0.5, 0, 1, 0.05));
    private final NumberSetting maxSpeed = add(new NumberSetting("Max Speed", "The fastest it turns, degrees per second", 180, 30, 720, 10));
    private final NumberSetting stickiness = add(new NumberSetting("Stickiness", "How much the mouse slows on the target", 0.3, 0, 0.8, 0.05));
    private final NumberSetting margin = add(new NumberSetting("Margin", "How deep inside the box it aims, past the TriggerBot edge margin", 0.12, 0, 0.3, 0.01));
    private final NumberSetting prediction = add(new NumberSetting("Prediction", "Leads a moving target, in ticks", 1, 0, 4, 0.25));
    private final BooleanSetting onlyMoving = add(new BooleanSetting("Only Moving Mouse", "Pulls only while you move the mouse yourself", true));
    private final BooleanSetting onlyClicking = add(new BooleanSetting("Only Clicking", "Pulls only while the attack button is held", false));
    private final BooleanSetting withTrigger = add(new BooleanSetting("Only With TriggerBot", "Works only while TriggerBot is on", false));
    private final BooleanSetting weaponOnly = add(new BooleanSetting("Weapon Only", "Only with a sword, axe, trident or mace in hand", false));
    private final BooleanSetting invisible = add(new BooleanSetting("Invisible", "Helps on invisible entities too", false));

    private static volatile @Nullable AimAssist instance;

    private @Nullable Entity target;
    private long acquiredAt;
    private long lastFrame;
    private long lastMouseMove;
    private double addX;
    private double addY;
    private double mouseScale = 1;

    public AimAssist() {
        super("AimAssist", "Smoothly pulls your aim onto targets in front of you, made for TriggerBot", Category.COMBAT);
        instance = this;
    }

    @Override
    protected void onDisable() {
        target = null;
        addX = 0;
        addY = 0;
        mouseScale = 1;
    }

    public static double turnX(double mouse) {
        AimAssist module = instance;
        if (module == null || !module.isEnabled()) return mouse;
        return mouse * module.mouseScale + module.addX;
    }

    public static double turnY(double mouse) {
        AimAssist module = instance;
        if (module == null || !module.isEnabled()) return mouse;
        return mouse * module.mouseScale + module.addY;
    }

    public static void frame(boolean mouseMoved) {
        AimAssist module = instance;
        if (module == null || !module.isEnabled()) return;
        module.update(mouseMoved);
    }

    private void update(boolean mouseMoved) {
        addX = 0;
        addY = 0;
        mouseScale = 1;
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9, 0.05);
        lastFrame = now;
        if (mouseMoved) lastMouseMove = now;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null || player.isSpectator() || dt <= 0) {
            target = null;
            return;
        }
        if (withTrigger.isEnabled() && !dev.boot.Ruhtles.MODULES.get(TriggerBot.class).isEnabled()) return;
        if (weaponOnly.isEnabled() && !AttackUtil.isWeapon(player.getMainHandItem())) return;
        AttackAura aura = dev.boot.Ruhtles.MODULES.get(AttackAura.class);
        if (aura.isEnabled() && aura.getTarget() != null) return;

        Vec3 eyes = player.getEyePosition();
        Rotation look = Rotation.fromPlayer(player);
        Vec3 dir = look.direction();
        Entity picked = pick(player, eyes, dir);
        if (picked != target) {
            target = picked;
            acquiredAt = now;
        }
        if (target == null) return;

        AABB box = predicted(target);
        AABB inner = shrink(box, margin.get());
        boolean onTarget = box.contains(eyes) || inner.clip(eyes, eyes.add(dir.scale(range.get() + 1))).isPresent();
        boolean onBox = onTarget || box.clip(eyes, eyes.add(dir.scale(range.get() + 1))).isPresent();
        if (onBox) mouseScale = 1 - stickiness.get();
        if (onTarget) return;
        if (onlyMoving.isEnabled() && now - lastMouseMove > 120_000_000L) return;
        if (onlyClicking.isEnabled() && !mc.options.keyAttack.isDown()) return;

        Rotation wanted = RotationUtil.toLocation(eyes, nearestPoint(eyes, dir, inner));
        double yawError = Mth.wrapDegrees(wanted.yaw() - look.yaw());
        double pitchError = wanted.pitch() - look.pitch();
        double ease = Math.min(1, (now - acquiredAt) / 2.5e8);
        ease = ease * ease * (3 - 2 * ease);
        double pull = 1 - Math.exp(-speed.get() * dt);
        double stepYaw = yawError * pull * ease;
        double stepPitch = pitchError * pull * ease * vertical.get();
        double most = maxSpeed.get() * dt;
        stepYaw = Mth.clamp(stepYaw, -most, most);
        stepPitch = Mth.clamp(stepPitch, -most, most);
        addX = stepYaw / 0.15;
        addY = stepPitch / 0.15;
    }

    private @Nullable Entity pick(LocalPlayer player, Vec3 eyes, Vec3 dir) {
        double reach = range.get();
        double limit = fov.get() / 2;
        if (target != null && valid(player, target) && angle(eyes, dir, target) < limit * 1.3 && inRange(eyes, target, reach)) return target;
        Entity best = null;
        double bestAngle = limit;
        AABB search = player.getBoundingBox().inflate(reach + 1);
        for (Entity entity : player.level().getEntities(player, search, e -> valid(player, e))) {
            if (!inRange(eyes, entity, reach)) continue;
            double a = angle(eyes, dir, entity);
            if (a < bestAngle) {
                bestAngle = a;
                best = entity;
            }
        }
        return best;
    }

    private boolean valid(LocalPlayer player, Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.getHealth() <= 0 || entity instanceof ArmorStand) return false;
        if (entity.isInvisible() && !invisible.isEnabled()) return false;
        if (!EntityUtil.isTargetable(entity, targets.isEnabled("Players"), targets.isEnabled("Mobs"), targets.isEnabled("Animals"))) return false;
        if (entity instanceof Player other && (other.isCreative() || other.isSpectator())) return false;
        if (!TargetFilter.allowed(entity)) return false;
        AABB box = entity.getBoundingBox();
        Vec3 eyes = player.getEyePosition();
        return RayTraceUtil.canSee(player, box.getCenter()) || RayTraceUtil.canSee(player, entity.getEyePosition())
            || RayTraceUtil.canSee(player, RotationUtil.closestPoint(eyes, box));
    }

    private static boolean inRange(Vec3 eyes, Entity entity, double reach) {
        return eyes.distanceTo(RotationUtil.closestPoint(eyes, entity.getBoundingBox())) <= reach;
    }

    private static double angle(Vec3 eyes, Vec3 dir, Entity entity) {
        Vec3 to = nearestPoint(eyes, dir, entity.getBoundingBox()).subtract(eyes);
        double length = to.length();
        if (length < 1.0e-4) return 0;
        return Math.toDegrees(Math.acos(Mth.clamp(to.dot(dir) / length, -1, 1)));
    }

    private static Vec3 nearestPoint(Vec3 eyes, Vec3 dir, AABB box) {
        Vec3 center = box.getCenter();
        double t = Math.max(0.1, center.subtract(eyes).dot(dir));
        Vec3 onRay = eyes.add(dir.scale(t));
        return new Vec3(Mth.clamp(onRay.x, box.minX, box.maxX), Mth.clamp(onRay.y, box.minY, box.maxY), Mth.clamp(onRay.z, box.minZ, box.maxZ));
    }

    private AABB predicted(Entity entity) {
        Vec3 motion = entity.position().subtract(entity.xo, entity.yo, entity.zo);
        return entity.getBoundingBox().move(motion.scale(prediction.get()));
    }

    private static AABB shrink(AABB box, double margin) {
        return box.deflate(Math.min(margin, box.getXsize() / 2 - 0.01), Math.min(margin, box.getYsize() / 2 - 0.01), Math.min(margin, box.getZsize() / 2 - 0.01));
    }
}
