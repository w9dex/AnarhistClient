package dev.mixin.optimization.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CrossbowItem.class)
public abstract class CrossbowChargeMixin {
    @WrapOperation(method = "getChargeDuration", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;modifyCrossbowChargingTime(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;F)F"))
    private static float ruhtles$plainCrossbow(ItemStack stack, LivingEntity holder, float time, Operation<Float> original) {
        return stack.getEnchantments().isEmpty() ? Math.max(0.0F, time) : original.call(stack, holder, time);
    }
}
