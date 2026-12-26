package dev.game.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;

public final class AttackUtil {
    private AttackUtil() {
    }

    public static boolean isWeapon(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(Items.TRIDENT) || stack.is(Items.MACE);
    }

    public static void attack(Entity target) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return;
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        SwingAnimation animation = held.getAttackAnimation();
        PiercingWeapon piercing = held.get(DataComponents.PIERCING_WEAPON);
        if (piercing != null) {
            mc.gameMode.piercingAttack(animation, piercing);
            return;
        }
        mc.gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND, animation, false);
        player.connection.send(ServerboundPunchPacket.INSTANCE);
    }
}
