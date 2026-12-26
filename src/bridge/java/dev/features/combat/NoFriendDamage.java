package dev.features.combat;

import dev.core.event.entity.player.AttackEntityEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.game.entity.Friends;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

public class NoFriendDamage extends Module {
    private final BooleanSetting namedMobs = add(new BooleanSetting("Named Mobs", "Also spare mobs named like a friend", false));

    public NoFriendDamage() {
        super("NoFriendDamage", "Cancels hits on friends", Category.COMBAT);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onAttack(AttackEntityEvent event) {
        if (isFriend(event.entity)) event.cancel();
    }

    private boolean isFriend(Entity entity) {
        if (entity instanceof Player player) return Friends.isFriend(player.getGameProfile().name());
        return namedMobs.isEnabled() && entity != null && entity.getCustomName() != null && Friends.isFriend(entity.getCustomName().getString());
    }
}
