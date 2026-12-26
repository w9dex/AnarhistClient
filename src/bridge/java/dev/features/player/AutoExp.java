package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.rotation.Rotation;
import dev.game.rotation.RotationRequest;
import dev.game.inventory.ItemUse;
import dev.game.inventory.PlayerInv;
import dev.features.combat.aura.SentRotation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.concurrent.ThreadLocalRandom;

public class AutoExp extends Module {
    private static final int PRIORITY = 55;
    private static final EquipmentSlot[] GEAR = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks between two bottles", 3, 1, 20, 1));
    private final NumberSetting stop = add(new NumberSetting("Stop Percent", "Stop once every Mending item has this much durability", 100, 10, 100, 1));

    private int previous = -1;
    private int wait;
    private int aiming;
    private float pitch = 89;

    public AutoExp() {
        super("AutoExp", "Throws experience bottles to repair Mending gear", Category.PLAYER);
    }

    @Override
    protected void onDisable() {
        restore();
        aiming = 0;
    }

    private void restore() {
        if (previous >= 0) PlayerInv.select(previous);
        previous = -1;
    }

    private static boolean mending(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return false;
        for (Holder<Enchantment> enchantment : stack.getEnchantments().keySet()) {
            if (enchantment.is(Enchantments.MENDING)) return true;
        }
        return false;
    }

    private boolean needsRepair(LocalPlayer player) {
        double limit = stop.get() / 100.0;
        for (EquipmentSlot slot : GEAR) {
            ItemStack stack = slot == EquipmentSlot.MAINHAND && previous >= 0 ? PlayerInv.get(previous) : player.getItemBySlot(slot);
            if (!mending(stack)) continue;
            double left = 1 - stack.getDamageValue() / (double) stack.getMaxDamage();
            if (limit >= 1 ? stack.getDamageValue() > 0 : left < limit) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return;
        if (wait > 0) wait--;
        if (mc.gui.screen() != null || player.isUsingItem() || !needsRepair(player)) {
            restore();
            aiming = 0;
            return;
        }
        int bottle = PlayerInv.findHotbar(stack -> stack.is(Items.EXPERIENCE_BOTTLE));
        if (bottle < 0) {
            restore();
            aiming = 0;
            return;
        }
        if (aiming == 0) pitch = 87 + ThreadLocalRandom.current().nextFloat() * 3;
        new RotationRequest(new Rotation(player.getYRot(), pitch))
            .priority(PRIORITY)
            .silent(true)
            .speed(45, 40)
            .timeout(4)
            .submit();
        aiming++;
        if (wait > 0) return;
        Rotation sent = SentRotation.last();
        if (sent == null || sent.pitch() < 80) {
            if (aiming > 20) {
                aiming = 0;
                wait = 20;
            }
            return;
        }
        if (player.getCooldowns().isOnCooldown(PlayerInv.get(bottle))) return;
        if (previous < 0) previous = PlayerInv.inventory().getSelectedSlot();
        PlayerInv.select(bottle);
        float yaw = player.getYRot();
        float xRot = player.getXRot();
        player.setYRot(sent.yaw());
        player.setXRot(sent.pitch());
        try {
            ItemUse.use();
        } finally {
            player.setYRot(yaw);
            player.setXRot(xRot);
        }
        wait = delay.getInt();
    }

    @EventHandler
    private void onTickPost(TickEvent.Post event) {
        if (previous >= 0 && wait > 1) restore();
    }
}
