package dev.features.player;

import dev.core.event.game.TickEvent;
import dev.core.event.world.PlaySoundEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.inventory.ItemUse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Items;

import java.util.concurrent.ThreadLocalRandom;

public class AutoFish extends Module {
    private final NumberSetting reaction = add(new NumberSetting("Reaction", "Ticks before reeling in after a bite", 3, 1, 10, 1));
    private final NumberSetting recast = add(new NumberSetting("Recast", "Ticks before casting again", 15, 5, 60, 1));

    private int reelIn = -1;
    private int castIn = -1;

    public AutoFish() {
        super("AutoFish", "Reels in and casts again on its own", Category.MISC);
    }

    private static boolean holdingRod(LocalPlayer player) {
        return player.getMainHandItem().is(Items.FISHING_ROD);
    }

    @EventHandler
    private void onSound(PlaySoundEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || reelIn >= 0) return;
        FishingHook hook = player.fishing;
        if (hook == null || !event.sound.getIdentifier().equals(SoundEvents.FISHING_BOBBER_SPLASH.location())) return;
        if (hook.distanceToSqr(event.sound.getX(), event.sound.getY(), event.sound.getZ()) > 2.5 * 2.5) return;
        reelIn = reaction.getInt() + ThreadLocalRandom.current().nextInt(0, 3);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || !holdingRod(player)) {
            reelIn = -1;
            castIn = -1;
            return;
        }
        if (reelIn >= 0 && reelIn-- == 0) {
            if (player.fishing != null) ItemUse.use();
            castIn = recast.getInt() + ThreadLocalRandom.current().nextInt(0, 6);
            reelIn = -1;
            return;
        }
        if (castIn >= 0 && castIn-- == 0 && player.fishing == null) ItemUse.use();
    }
}
