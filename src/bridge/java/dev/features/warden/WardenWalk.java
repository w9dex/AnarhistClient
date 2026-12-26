package dev.features.warden;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.goals.GoalGetToBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

final class WardenWalk {
    private IBaritone owner;
    private GoalGetToBlock goal;

    void approach(Minecraft mc, BlockPos target) {
        if (goal != null) return;
        owner = BaritoneAPI.getProvider().getBaritoneForPlayer(mc.player);
        if (owner == null) return;
        goal = new GoalGetToBlock(target);
        owner.getCustomGoalProcess().setGoalAndPath(goal);
    }

    void stop() {
        if (owner != null && owner.getCustomGoalProcess().getGoal() == goal && owner.getCustomGoalProcess().isActive())
            owner.getCustomGoalProcess().onLostControl();
        owner = null;
        goal = null;
    }
}
