package dev.features.combat;

import dev.features.combat.aura.AttackAura;
import dev.core.event.entity.player.StartAttackEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import dev.game.combat.AttackUtil;
import dev.features.combat.aura.CritHelper;
import dev.game.entity.EntityUtil;
import dev.game.world.RayTraceUtil;
import dev.features.combat.aura.SprintControl;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

public class TriggerBot extends Module {
    private static final int MAX_CRIT_WAIT_TICKS = 12;
    private static final long LOST_GRACE_MS = 600;

    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "What it attacks", List.of("Players", "Mobs", "Animals"), "Players", "Mobs"));
    private final BooleanSetting invisible = add(new BooleanSetting("Invisible", "Attack invisible entities too", false));
    private final ModeSetting crits = add(new ModeSetting("Crits", "Off: hit at full charge. Smart: wait for a crit while one is coming. Only Crits: every hit is a crit",
        "Smart", List.of("Off", "Smart", "Only Crits")));
    private final ModeSetting sprintReset = add(new ModeSetting("Sprint Reset", "Stop sprinting a tick before a crit. Legit: the sprint key. W-Tap: forward too",
        "Legit", List.of("Off", "Legit", "W-Tap")).visibleWhen(() -> !crits.is("Off")));
    private final NumberSetting charge = add(new NumberSetting("Charge", "How charged the weapon must be, 1 is full", 0.95, 0.8, 1, 0.01));
    private final NumberSetting reactionMin = add(new NumberSetting("Reaction Min", "Milliseconds before the first hit on a new target", 45, 0, 300, 5));
    private final NumberSetting reactionMax = add(new NumberSetting("Reaction Max", "", 110, 0, 400, 5));
    private final NumberSetting shrink = add(new NumberSetting("Edge Margin", "How far from the edge of the box the ray must hit", 0.05, 0, 0.2, 0.01));
    private final BooleanSetting hurtTime = add(new BooleanSetting("Hurt Time", "Wait until the target can take full damage again", true));
    private final BooleanSetting weaponOnly = add(new BooleanSetting("Weapon Only", "Only with a sword, axe, trident or mace in hand", false));
    private final BooleanSetting whileUsing = add(new BooleanSetting("While Using", "Also while eating, drinking or blocking", false));

    private static volatile TriggerBot instance;
    private Entity seen;
    private Entity remembered;
    private long lastSeen;
    private long seenAt;
    private long reaction;
    private int critWait;

    public TriggerBot() {
        super("TriggerBot", "Attacks what you aim at, only when the hit counts", Category.COMBAT);
        instance = this;
    }

    public static Entity current() {
        TriggerBot module = instance;
        return module != null && module.isEnabled() ? module.seen : null;
    }

    @Override
    protected void onDisable() {
        seen = null;
        remembered = null;
        critWait = 0;
    }

    private boolean validTarget(LocalPlayer player, Entity entity) {
        if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.getHealth() <= 0 || entity instanceof ArmorStand) return false;
        if (entity.isInvisible() && !invisible.isEnabled()) return false;
        if (!EntityUtil.isTargetable(entity, targets.isEnabled("Players"), targets.isEnabled("Mobs"), targets.isEnabled("Animals"))) return false;
        if (entity instanceof Player other && (other.isCreative() || other.isSpectator())) return false;
        return TargetFilter.allowed(entity);
    }

    private static Rotation serverRotation(LocalPlayer player) {
        RotationProcess process = RotationProcess.get();
        return process.isRotating() ? process.getServerRotation() : Rotation.fromPlayer(player);
    }

    private boolean rayChecks(LocalPlayer player, Entity target) {
        double reach = player.entityInteractionRange();
        Rotation rotation = serverRotation(player);
        Entity hit = RayTraceUtil.raytrace(player, rotation, reach, e -> e != player && e.isPickable() && !e.isSpectator());
        if (hit != target) return false;

        Vec3 eyes = player.getEyePosition();
        Vec3 end = eyes.add(rotation.direction().scale(reach));
        AABB box = target.getBoundingBox();
        double margin = shrink.get();
        AABB inner = box.deflate(Math.min(margin, box.getXsize() / 2 - 0.01), Math.min(margin, box.getYsize() / 2 - 0.01), Math.min(margin, box.getZsize() / 2 - 0.01));
        Optional<Vec3> point = box.contains(eyes) ? Optional.of(eyes) : inner.clip(eyes, end);
        if (point.isEmpty()) return false;
        if (!RayTraceUtil.canSee(player, point.get())) return false;
        return CritHelper.get().distanceCheck(player, target, reach);
    }

    private boolean critAllows(LocalPlayer player, Entity target) {
        CritHelper helper = CritHelper.get();
        double reach = player.entityInteractionRange();
        boolean canCrit = target instanceof LivingEntity && helper.critState(player);
        return switch (crits.get()) {
            case "Only Crits" -> canCrit || helper.restricted(player);
            case "Smart" -> canCrit || helper.restricted(player) || player.onGround() && !player.input.keyPresses.jump() || critWait >= MAX_CRIT_WAIT_TICKS;
            default -> true;
        };
    }

    private void prepareSprintReset(LocalPlayer player, Entity target) {
        if (!player.isSprinting() || crits.is("Off") || sprintReset.is("Off")) return;
        CritHelper helper = CritHelper.get();
        if (player.onGround() || player.getDeltaMovement().y > 0.0030162615090425808 || helper.restricted(player)) return;
        if (player.getAttackStrengthScale(1.5f) < charge.get()) return;
        SprintControl.Mode mode = sprintReset.is("W-Tap") ? SprintControl.Mode.W_TAP : SprintControl.Mode.MOVE_STOP;
        if (mode == SprintControl.Mode.STOP) player.setSprinting(false);
        SprintControl.request(mode);
    }

    @EventHandler
    private void onStartAttack(StartAttackEvent event) {
        if (seen != null && (event.hitResult == null || event.hitResult.getType() == HitResult.Type.MISS)) event.setCancelled(true);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null || player.isSpectator()) {
            seen = null;
            return;
        }
        if (player.isUsingItem() && !whileUsing.isEnabled()) return;
        AttackAura aura = dev.boot.Ruhtles.MODULES.get(AttackAura.class);
        if (aura.isEnabled() && aura.getTarget() != null) {
            seen = null;
            return;
        }
        if (weaponOnly.isEnabled() && !AttackUtil.isWeapon(player.getMainHandItem())) return;

        Entity target = mc.hitResult instanceof EntityHitResult hit && hit.getType() == HitResult.Type.ENTITY ? hit.getEntity() : null;
        if (RotationProcess.get().isSilent()) {
            target = RayTraceUtil.raytrace(player, serverRotation(player), player.entityInteractionRange(), e -> e != player && e.isPickable() && !e.isSpectator());
        }
        long now = System.currentTimeMillis();
        if (target == null || !validTarget(player, target)) {
            seen = null;
            if (remembered != null && now - lastSeen > LOST_GRACE_MS) {
                remembered = null;
                critWait = 0;
            }
            return;
        }
        if (target != remembered || now - lastSeen > LOST_GRACE_MS) {
            seenAt = now;
            double min = Math.min(reactionMin.get(), reactionMax.get());
            double max = Math.max(reactionMin.get(), reactionMax.get());
            reaction = (long) (min + ThreadLocalRandom.current().nextDouble() * Math.max(0, max - min));
            critWait = 0;
        }
        seen = target;
        remembered = target;
        lastSeen = now;
        boolean hunted = ElytraTarget.current() == target;
        if (!hunted && now - seenAt < reaction) return;

        prepareSprintReset(player, target);
        if (player.getAttackStrengthScale(0.5f) < charge.get()) return;
        if (hurtTime.isEnabled() && target instanceof LivingEntity living && living.hurtTime > 1) return;
        if (!rayChecks(player, target)) return;
        if (!critAllows(player, target)) {
            critWait++;
            return;
        }
        AttackUtil.attack(target);
        critWait = 0;
    }
}
