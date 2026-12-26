package dev.features.combat;

import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.MultiModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

import java.util.List;

public class Teams extends Module {
    private final MultiModeSetting checks = add(new MultiModeSetting("Checks", "How a teammate is recognised",
        List.of("Scoreboard", "Name Color", "Armor Color"), "Scoreboard", "Name Color"));

    private static volatile Teams instance;

    public Teams() {
        super("Teams", "Teammates are never attacked", Category.MISC);
        instance = this;
    }

    public static boolean protects(Entity entity) {
        Teams module = instance;
        LocalPlayer self = Minecraft.getInstance().player;
        if (module == null || !module.isEnabled() || self == null || !(entity instanceof Player other) || other == self) return false;
        if (module.checks.isEnabled("Scoreboard") && self.getTeam() != null && self.isAlliedTo(other)) return true;
        if (module.checks.isEnabled("Name Color")) {
            TextColor mine = self.getDisplayName().getStyle().getColor();
            TextColor theirs = other.getDisplayName().getStyle().getColor();
            if (mine != null && mine.equals(theirs)) return true;
        }
        if (module.checks.isEnabled("Armor Color")) {
            int mine = armorColor(self);
            if (mine != -1 && mine == armorColor(other)) return true;
        }
        return false;
    }

    private static int armorColor(Player player) {
        for (EquipmentSlot slot : new EquipmentSlot[] { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET }) {
            ItemStack stack = player.getItemBySlot(slot);
            DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
            if (dyed != null) return dyed.rgb();
        }
        return -1;
    }
}
