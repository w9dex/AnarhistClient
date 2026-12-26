package dev.features.movement;

import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.event.bus.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemUseAnimation;

import java.util.List;

public class NoSlow extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Grim: bow, crossbow and a Riptide trident at full speed and sprinting, Grim does not slow those. Pattern: also food and the shield every other tick, flags on stricter Grim builds. Vanilla: never slowed, only without an anticheat",
        "Grim", List.of("Grim", "Grim Cancel", "Pattern", "Vanilla")));
    private final ModeSetting cancel = add(new ModeSetting("Cancel", "How the use is cancelled for the server right after it starts. Release: a release-use packet. Slot: a hotbar switch away and back. Then the use starts again at once, so the food is still eaten, but Grim no longer checks the slowdown",
        "Release", List.of("Release", "Slot")));
    private final ModeSetting pattern = add(new ModeSetting("Pattern", "How often a tick goes at full speed",
        "1 of 3", List.of("1 of 2", "1 of 3")));
    private final MultiModeSetting items = add(new MultiModeSetting("Items", "Which item uses are not slowed",
        List.of("Food", "Shield", "Bow", "Other"), "Food", "Shield", "Bow", "Other"));
    private final BooleanSetting sprint = add(new BooleanSetting("Sprint", "Keeps sprinting while drawing a bow, a crossbow or a Riptide trident", true));

    private static NoSlow instance;

    private int useTicks;

    public NoSlow() {
        super("NoSlow", "No slowdown while eating, drinking, blocking or drawing a bow", Category.MOVEMENT);
        pattern.visibleWhen(() -> mode.is("Pattern"));
        items.visibleWhen(() -> !mode.is("Grim"));
        cancel.visibleWhen(() -> mode.is("Grim Cancel"));
        instance = this;
    }

    @Override
    protected void onEnable() {
        useTicks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        LocalPlayer player = Minecraft.getInstance().player;
        useTicks = player != null && player.isUsingItem() ? useTicks + 1 : 0;
        if (useTicks == 1 && mode.is("Grim Cancel") && covers(player) && !bow(player)) cancelForServer(player);
    }

    /** Ends the use on the server's side only; Grim then stops treating us as using an item, so no slowdown is checked. */
    private void cancelForServer(LocalPlayer player) {
        var connection = player.connection;
        if (cancel.is("Slot")) {
            int slot = player.getInventory().getSelectedSlot();
            connection.send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket((slot + 1) % 9));
            connection.send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(slot));
        } else {
            connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
                net.minecraft.core.BlockPos.ZERO, net.minecraft.core.Direction.DOWN));
        }
        // Start the use again right away so the server still eats/drinks it to the end; only Grim's slowdown tracking stays off.
        connection.send(new net.minecraft.network.protocol.game.ServerboundUseItemPacket(
            player.getUsedItemHand(), 0, player.getYRot(), player.getXRot()));
    }

    private static boolean bow(LocalPlayer player) {
        ItemUseAnimation animation = player.getUseItem().getUseAnimation();
        if (animation == ItemUseAnimation.BOW || animation == ItemUseAnimation.CROSSBOW) return true;
        return animation == ItemUseAnimation.TRIDENT
            && net.minecraft.world.item.enchantment.EnchantmentHelper.getTridentSpinAttackStrength(player.getUseItem(), player) > 0;
    }

    public static boolean slowed(LocalPlayer player) {
        NoSlow module = instance;
        if (module == null || !module.isEnabled() || player.isPassenger()) return true;
        if (module.mode.is("Grim")) return !bow(player);
        if (module.mode.is("Grim Cancel")) return !bow(player) && !(module.covers(player) && module.useTicks >= 1);
        if (!module.covers(player)) return true;
        if (module.mode.is("Vanilla")) return false;
        int every = module.pattern.is("1 of 3") ? 3 : 2;
        return module.useTicks % every != 1;
    }

    public static boolean stopsSprint(LocalPlayer player) {
        NoSlow module = instance;
        if (module == null || !module.isEnabled() || !module.sprint.isEnabled()) return true;
        if (module.mode.is("Vanilla")) return !module.covers(player);
        return !bow(player);
    }

    private boolean covers(LocalPlayer player) {
        ItemUseAnimation animation = player.getUseItem().getUseAnimation();
        return switch (animation) {
            case EAT, DRINK -> items.isEnabled("Food");
            case BLOCK -> items.isEnabled("Shield");
            case BOW, CROSSBOW, TRIDENT -> items.isEnabled("Bow");
            default -> items.isEnabled("Other");
        };
    }
}
