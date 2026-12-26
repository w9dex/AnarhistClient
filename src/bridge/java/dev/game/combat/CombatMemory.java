package dev.game.combat;

import dev.boot.Ruhtles;
import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.features.combat.aura.AttackAura;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

public final class CombatMemory {
    private static final CombatMemory INSTANCE = new CombatMemory();
    private static final long FORGET_MS = 3000;

    private @Nullable LivingEntity lastHit;
    private long lastHitAt;
    private long lastAttackAt;
    private boolean lastAttackCrit;

    private CombatMemory() {
    }

    public static CombatMemory get() {
        return INSTANCE;
    }

    public void init() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        lastHit = null;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        lastHit = null;
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        lastAttackAt = System.currentTimeMillis();
        lastAttackCrit = isCrit();
        if (event.entity instanceof LivingEntity living) {
            lastHit = living;
            lastHitAt = lastAttackAt;
        }
    }

    public static boolean isCrit() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.fallDistance > 0 && !mc.player.onGround() && !mc.player.onClimbable()
            && !mc.player.isInWater() && !mc.player.isPassenger() && !mc.player.isSprinting();
    }

    public @Nullable LivingEntity target() {
        Entity aura = Ruhtles.MODULES.get(AttackAura.class).getTarget();
        if (aura instanceof LivingEntity living && living.isAlive()) return living;
        if (lastHit != null && lastHit.isAlive() && System.currentTimeMillis() - lastHitAt < FORGET_MS) return lastHit;
        return null;
    }

    public @Nullable LivingEntity lockedTarget() {
        AttackAura aura = Ruhtles.MODULES.get(AttackAura.class);
        if (aura.isEnabled() && aura.getTarget() instanceof LivingEntity living && living.isAlive()) return living;
        LivingEntity elytra = dev.features.combat.ElytraTarget.current();
        if (elytra != null && elytra.isAlive()) return elytra;
        Entity trigger = dev.features.combat.TriggerBot.current();
        if (trigger instanceof LivingEntity living && living.isAlive()) return living;
        return null;
    }

    public boolean wasHitRecently(Entity entity) {
        return entity == lastHit && System.currentTimeMillis() - lastHitAt < FORGET_MS;
    }

    public long lastAttackAt() {
        return lastAttackAt;
    }

    public boolean lastAttackCrit() {
        return lastAttackCrit;
    }
}
