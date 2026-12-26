package dev.features.combat;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ModeSetting;
import dev.core.event.bus.EventHandler;
import dev.game.combat.CombatMemory;
import dev.game.inventory.PlayerInv;
import dev.game.entity.TargetFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.EntityHitResult;

import java.util.List;

public class AutoWeapon extends Module {
    private final ModeSetting prefer = add(new ModeSetting("Prefer", "Best: the most damage. Sword or Axe: that kind first", "Best", List.of("Best", "Sword", "Axe")));

    public AutoWeapon() {
        super("AutoWeapon", "Takes the best weapon when you aim at a target", Category.COMBAT);
    }

    private double score(ItemStack stack) {
        double damage = 0;
        for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)) damage += entry.modifier().amount();
        }
        if (damage <= 0) return -1;
        if (prefer.is("Sword") && stack.is(ItemTags.SWORDS)) damage += 100;
        if (prefer.is("Axe") && stack.is(ItemTags.AXES)) damage += 100;
        return damage;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || player.isUsingItem()) return;
        Entity aimed = mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
        Entity target = aimed instanceof LivingEntity && TargetFilter.allowed(aimed) ? aimed : CombatMemory.get().target();
        if (target == null || target.distanceTo(player) > player.entityInteractionRange() + 2) return;
        int best = -1;
        double bestScore = score(player.getMainHandItem()) + 0.01;
        for (int i = 0; i < 9; i++) {
            double s = score(PlayerInv.get(i));
            if (s > bestScore) {
                bestScore = s;
                best = i;
            }
        }
        if (best >= 0 && player.getAttackStrengthScale(0.5f) < 0.6f) PlayerInv.select(best);
    }
}
