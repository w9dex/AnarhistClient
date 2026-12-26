package dev.game.entity;

import dev.features.combat.AntiBot;
import dev.features.combat.FriendsModule;
import dev.features.combat.Teams;
import net.minecraft.world.entity.Entity;

public final class TargetFilter {
    private TargetFilter() {
    }

    public static boolean allowed(Entity entity) {
        return !dev.gfx.world.BeeBus.isEffect(entity) && !FriendsModule.protects(entity) && !Teams.protects(entity) && !AntiBot.isBot(entity);
    }
}
