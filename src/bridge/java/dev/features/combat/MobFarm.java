package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationProcess;
import dev.game.rotation.RotationUtil;
import dev.game.combat.AttackUtil;
import dev.game.world.BlockAim;
import dev.game.entity.EntityUtil;
import dev.game.inventory.FarmKit;
import dev.game.inventory.PlayerInv;
import dev.game.world.RayTraceUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MobFarm extends Module {
    private static final int PRIORITY = 80;

    private final MultiModeSetting targets = add(new MultiModeSetting("Targets", "What it hits", List.of("Hostile", "Passive"), "Hostile"));
    private final NumberSetting charge = add(new NumberSetting("Charge", "How charged the weapon must be to hit", 0.92, 0.5, 1, 0.01));
    private final NumberSetting aimIn = add(new NumberSetting("Aim In", "How fast the look turns to the mob, degrees per tick", 50, 10, 180, 5));
    private final NumberSetting aimOut = add(new NumberSetting("Aim Out", "How fast the look glides back to the camera when no mob is left, degrees per tick", 25, 5, 180, 5));
    private final BooleanSetting babies = add(new BooleanSetting("Babies", "Also hits baby mobs, which drop nothing", false));
    private final NumberSetting minHealth = add(new NumberSetting("Min Health", "Stops hitting below this many hearts, 0 to never stop", 4, 0, 10, 0.5));
    private final NumberSetting saveWeapon = add(new NumberSetting("Save Weapon", "Puts a weapon away with this many uses or fewer left", 10, 0, 200, 5));
    private final BooleanSetting warnFull = add(new BooleanSetting("Warn Full", "Tells you when the inventory is full and the loot is being lost", true));

    private @Nullable Entity target;
    private final Map<Integer, Integer> missed = new HashMap<>();
    private final Map<Integer, Long> ignoredUntil = new HashMap<>();
    private @Nullable Entity lastHit;
    private int lastHitHurt;
    private int checkIn = -1;

    public MobFarm() {
        super("MobFarm", "Hits the mobs at your farm for you, never players", Category.MISC);
    }

    @Override
    protected void onDisable() {
        target = null;
        lastHit = null;
        missed.clear();
        ignoredUntil.clear();
    }

    private boolean valid(LocalPlayer player, Entity entity, double range) {
        if (entity instanceof Player || entity == player) return false;
        Long until = ignoredUntil.get(entity.getId());
        if (until != null && until > System.currentTimeMillis()) return false;
        if (!EntityUtil.isTargetable(entity, false, targets.isEnabled("Hostile"), targets.isEnabled("Passive"))) return false;
        if (!babies.isEnabled() && entity instanceof LivingEntity living && living.isBaby()) return false;
        Vec3 eyes = player.getEyePosition();
        AABB box = entity.getBoundingBox();
        if (EntityUtil.distanceToBox(eyes, box) > range) return false;
        return RayTraceUtil.canSee(player, RotationUtil.closestPoint(eyes, box)) || RayTraceUtil.canSee(player, box.getCenter());
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.gui.screen() != null || player.isUsingItem() || !player.isAlive()) return;
        verifyLastHit();

        if (minHealth.get() > 0 && player.getHealth() <= minHealth.get() * 2) {
            FarmKit.notice("mob-health", "MobFarm", "Мало здоровья, не бью. Подлечись", true);
            target = null;
            return;
        }
        if (warnFull.isEnabled() && FarmKit.inventoryFull()) {
            FarmKit.notice("mob-full", "MobFarm", "Инвентарь полон, лут с мобов пропадает", false);
        }
        if (!weaponReady(player)) return;

        double range = player.entityInteractionRange();
        if (target == null || !target.isAlive() || target.isRemoved() || !valid(player, target, range + 0.5)) target = pick(mc, range + 0.5);
        if (target == null) return;

        if (player.getAttackStrengthScale(0.5f) >= charge.getFloat() && !player.cannotAttackWithItem(player.getMainHandItem(), 0)) {
            RotationProcess process = RotationProcess.get();
            Rotation look = process.isRotating() ? process.getServerRotation() : Rotation.fromPlayer(player);
            Entity hit = RayTraceUtil.raytrace(player, look, range, e -> e == target);
            if (hit == target && EntityUtil.distanceToBox(player.getEyePosition(), target.getBoundingBox()) <= range) {
                AttackUtil.attack(target);
                if (target instanceof LivingEntity living) {
                    lastHit = target;
                    lastHitHurt = living.hurtTime;
                    checkIn = 10;
                }
            }
        }

        Vec3 eyes = player.getEyePosition();
        BlockAim.aimRotation(RotationUtil.toLocation(eyes, RotationUtil.aimPoint(eyes, target.getBoundingBox())), PRIORITY, aimIn.getFloat(), aimOut.getFloat());
    }

    private void verifyLastHit() {
        if (checkIn < 0) return;
        if (!(lastHit instanceof LivingEntity living) || !living.isAlive()) {
            checkIn = -1;
            return;
        }
        if (living.hurtTime > lastHitHurt) {
            missed.remove(living.getId());
            checkIn = -1;
            return;
        }
        lastHitHurt = living.hurtTime;
        if (--checkIn > 0) return;
        checkIn = -1;
        int id = living.getId();
        int count = missed.merge(id, 1, Integer::sum);
        if (count >= 4) {
            missed.remove(id);
            ignoredUntil.put(id, System.currentTimeMillis() + 10_000);
            if (target == living) target = null;
            FarmKit.notice("mob-immune", "MobFarm", "Моб не получает урон, пропускаю его", false);
        }
    }

    private boolean weaponReady(LocalPlayer player) {
        int min = saveWeapon.getInt();
        ItemStack held = player.getMainHandItem();
        if (FarmKit.safe(held, min)) return true;
        int best = PlayerInv.findHotbar(stack -> stack.is(net.minecraft.tags.ItemTags.SWORDS) && FarmKit.safe(stack, min));
        if (best < 0) best = PlayerInv.findHotbar(stack -> stack.is(net.minecraft.tags.ItemTags.AXES) && FarmKit.safe(stack, min));
        if (best < 0) best = PlayerInv.emptyHotbar();
        FarmKit.notice("mob-weapon", "MobFarm", "Оружие почти сломано, убрал его", true);
        if (best < 0) return false;
        PlayerInv.select(best);
        return true;
    }

    private @Nullable Entity pick(Minecraft mc, double range) {
        LocalPlayer player = mc.player;
        Vec3 eyes = player.getEyePosition();
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : mc.level.getEntities(player, player.getBoundingBox().inflate(range + 1))) {
            if (!valid(player, entity, range)) continue;
            double d = EntityUtil.distanceToBox(eyes, entity.getBoundingBox());
            if (d < bestDistance) {
                bestDistance = d;
                best = entity;
            }
        }
        return best;
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        target = null;
        lastHit = null;
        missed.clear();
        ignoredUntil.clear();
    }
}
