package dev.game.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ExplosionDamage {
    public static final float CRYSTAL = 6;
    public static final float ANCHOR = 5;

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private ExplosionDamage() {
    }

    public static float damage(Vec3 center, float power, LivingEntity entity, AABB box, boolean ignoreTerrain, boolean bestArmor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.getDifficulty() == Difficulty.PEACEFUL || entity.isInvulnerable()) return 0;
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) return 0;
        double diameter = power * 2;
        Vec3 feet = new Vec3(box.getCenter().x, box.minY, box.getCenter().z);
        double dist = feet.distanceTo(center) / diameter;
        if (dist > 1) return 0;
        double impact = (1 - dist) * seenPercent(center, box, ignoreTerrain);
        float damage = (float) ((impact * impact + impact) / 2 * 7 * diameter + 1);

        if (entity instanceof Player) {
            Difficulty difficulty = mc.level.getDifficulty();
            if (difficulty == Difficulty.EASY) damage = Math.min(damage / 2 + 1, damage);
            else if (difficulty == Difficulty.HARD) damage = damage * 3 / 2;
        }
        DamageSource source = mc.level.damageSources().explosion(null, null);
        damage = CombatRules.getDamageAfterAbsorb(entity, damage, source, entity.getArmorValue(), (float) entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS));

        MobEffectInstance resistance = entity.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) damage = Math.max(damage * (25 - (resistance.getAmplifier() + 1) * 5) / 25f, 0);
        if (damage <= 0) return 0;

        int protection = bestArmor ? 32 : protection(entity);
        return protection > 0 ? CombatRules.getDamageAfterMagicAbsorb(damage, protection) : damage;
    }

    public static float damage(Vec3 center, float power, LivingEntity entity, boolean ignoreTerrain, boolean bestArmor) {
        return damage(center, power, entity, entity.getBoundingBox(), ignoreTerrain, bestArmor);
    }

    private static int protection(LivingEntity entity) {
        int total = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = entity.getItemBySlot(slot);
            ItemEnchantments enchantments = stack.getEnchantments();
            for (Holder<Enchantment> enchantment : enchantments.keySet()) {
                if (enchantment.is(Enchantments.PROTECTION)) total += enchantments.getLevel(enchantment);
                else if (enchantment.is(Enchantments.BLAST_PROTECTION)) total += enchantments.getLevel(enchantment) * 2;
            }
        }
        return total;
    }

    private static float seenPercent(Vec3 center, AABB box, boolean ignoreTerrain) {
        double sx = 1 / ((box.maxX - box.minX) * 2 + 1);
        double sy = 1 / ((box.maxY - box.minY) * 2 + 1);
        double sz = 1 / ((box.maxZ - box.minZ) * 2 + 1);
        double ox = (1 - Math.floor(1 / sx) * sx) / 2;
        double oz = (1 - Math.floor(1 / sz) * sz) / 2;
        int seen = 0;
        int total = 0;
        for (double x = 0; x <= 1; x += sx) {
            for (double y = 0; y <= 1; y += sy) {
                for (double z = 0; z <= 1; z += sz) {
                    Vec3 point = new Vec3(Mth.lerp(x, box.minX, box.maxX) + ox, Mth.lerp(y, box.minY, box.maxY), Mth.lerp(z, box.minZ, box.maxZ) + oz);
                    if (!blocked(point, center, ignoreTerrain)) seen++;
                    total++;
                }
            }
        }
        return total == 0 ? 0 : (float) seen / total;
    }

    private static boolean blocked(Vec3 from, Vec3 to, boolean ignoreTerrain) {
        Minecraft mc = Minecraft.getInstance();
        Boolean hit = BlockGetter.traverseBlocks(from, to, null, (ignored, pos) -> {
            BlockState state = mc.level.getBlockState(pos);
            if (ignoreTerrain && state.getBlock().getExplosionResistance() < 600) return null;
            BlockHitResult result = state.getCollisionShape(mc.level, pos).clip(from, to, pos);
            return result == null ? null : Boolean.TRUE;
        }, ignored -> Boolean.FALSE);
        return hit;
    }

    public static boolean crystalBase(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BlockState base = mc.level.getBlockState(pos);
        return (base.is(Blocks.OBSIDIAN) || base.is(Blocks.BEDROCK)) && mc.level.getBlockState(pos.above()).isAir();
    }
}
