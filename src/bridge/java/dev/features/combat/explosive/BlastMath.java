package dev.features.combat.explosive;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Client-side estimate of vanilla explosion damage: exposure, difficulty, armor, resistance and protection. */
final class BlastMath {
    static final float CRYSTAL_POWER = 6;
    static final float ANCHOR_POWER = 5;

    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private BlastMath() {
    }

    static float hurt(Vec3 blast, float power, LivingEntity victim, AABB box, @Nullable BlockPos removed) {
        Level level = Minecraft.getInstance().level;
        if (level == null || victim.isInvulnerable() || level.getDifficulty() == Difficulty.PEACEFUL) return 0;
        if (victim instanceof Player p && (p.isCreative() || p.isSpectator())) return 0;

        double reach = power * 2;
        Vec3 base = new Vec3((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
        double falloff = base.distanceTo(blast) / reach;
        if (falloff > 1) return 0;
        double impact = (1 - falloff) * exposure(level, blast, box, removed);
        float raw = (float) ((impact * impact + impact) / 2 * 7 * reach + 1);

        if (victim instanceof Player) {
            switch (level.getDifficulty()) {
                case EASY -> raw = Math.min(raw / 2 + 1, raw);
                case HARD -> raw *= 1.5f;
                default -> { }
            }
        }

        DamageSource source = level.damageSources().explosion(null, null);
        float afterArmor = CombatRules.getDamageAfterAbsorb(victim, raw, source, victim.getArmorValue(),
            (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS));

        MobEffectInstance resistance = victim.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) afterArmor = Math.max(0, afterArmor * (1 - (resistance.getAmplifier() + 1) * 0.2f));
        if (afterArmor <= 0) return 0;

        int epf = protectionPoints(victim);
        return epf > 0 ? CombatRules.getDamageAfterMagicAbsorb(afterArmor, epf) : afterArmor;
    }

    static float hurt(Vec3 blast, float power, LivingEntity victim, @Nullable BlockPos removed) {
        return hurt(blast, power, victim, victim.getBoundingBox(), removed);
    }

    static AABB predictedBox(LivingEntity entity, int ticks) {
        if (ticks <= 0) return entity.getBoundingBox();
        double dx = (entity.getX() - entity.xo) * ticks;
        double dz = (entity.getZ() - entity.zo) * ticks;
        double dy = entity.onGround() ? 0 : Math.max(-1.5, (entity.getY() - entity.yo) * ticks);
        return entity.getBoundingBox().move(dx, dy, dz);
    }

    private static int protectionPoints(LivingEntity victim) {
        int points = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemEnchantments enchants = victim.getItemBySlot(slot).getEnchantments();
            for (Holder<Enchantment> holder : enchants.keySet()) {
                int lvl = enchants.getLevel(holder);
                if (holder.is(Enchantments.PROTECTION)) points += lvl;
                else if (holder.is(Enchantments.BLAST_PROTECTION)) points += lvl * 2;
            }
        }
        return Math.min(points, 20);
    }

    private static float exposure(Level level, Vec3 blast, AABB box, @Nullable BlockPos removed) {
        double stepX = 1 / ((box.maxX - box.minX) * 2 + 1);
        double stepY = 1 / ((box.maxY - box.minY) * 2 + 1);
        double stepZ = 1 / ((box.maxZ - box.minZ) * 2 + 1);
        if (stepX < 0 || stepY < 0 || stepZ < 0) return 0;
        double padX = (1 - Math.floor(1 / stepX) * stepX) / 2;
        double padZ = (1 - Math.floor(1 / stepZ) * stepZ) / 2;
        int open = 0;
        int rays = 0;
        for (double fx = 0; fx <= 1; fx += stepX) {
            for (double fy = 0; fy <= 1; fy += stepY) {
                for (double fz = 0; fz <= 1; fz += stepZ) {
                    Vec3 sample = new Vec3(
                        box.minX + (box.maxX - box.minX) * fx + padX,
                        box.minY + (box.maxY - box.minY) * fy,
                        box.minZ + (box.maxZ - box.minZ) * fz + padZ);
                    if (!obstructed(level, sample, blast, removed)) open++;
                    rays++;
                }
            }
        }
        return rays == 0 ? 0 : (float) open / rays;
    }

    private static boolean obstructed(Level level, Vec3 from, Vec3 to, @Nullable BlockPos removed) {
        return BlockGetter.traverseBlocks(from, to, null, (ctx, pos) -> {
            if (pos.equals(removed)) return null;
            return level.getBlockState(pos).getCollisionShape(level, pos).clip(from, to, pos) != null ? Boolean.TRUE : null;
        }, ctx -> Boolean.FALSE);
    }
}
