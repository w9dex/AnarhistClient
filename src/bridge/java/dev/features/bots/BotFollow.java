package dev.features.bots;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

/**
 * "за мной" for a background bot (Britva BotSessionManager.followControlledPlayer, which Britva backed with
 * per-session Baritone). Ruhtles has no per-session Baritone on 26.3, so the bot walks straight at you: it turns
 * toward the controlled player each tick, walks while further than three blocks, jumps when it bumps into a wall
 * and sprints when far away.
 */
public final class BotFollow extends ClientInput {
    private static final double STOP_DISTANCE = 3.0;
    private static final double SPRINT_DISTANCE = 8.0;
    private static final double MAX_DISTANCE = 96.0;

    private final LocalPlayer bot;

    private BotFollow(LocalPlayer bot) {
        this.bot = bot;
    }

    /** Called inside the bot's context before its player ticks. */
    static void apply(BotSession session, LocalPlayer bot) {
        if (!session.follow || BotBaritone.following(session)) {
            if (bot.input instanceof BotFollow) bot.input = new ClientInput();
            return;
        }
        if (!(bot.input instanceof BotFollow)) bot.input = new BotFollow(bot);
    }

    @Override
    public void tick() {
        LocalPlayer target = BotContext.foregroundPlayer();
        boolean go = false;
        boolean sprint = false;
        if (target != null && target != bot && target.level().dimension().equals(bot.level().dimension())) {
            double dx = target.getX() - bot.getX();
            double dz = target.getZ() - bot.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance > STOP_DISTANCE && distance < MAX_DISTANCE) {
                float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                bot.setYRot(bot.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - bot.getYRot()), -30, 30));
                bot.setXRot(Mth.lerp(0.2f, bot.getXRot(), 0));
                go = true;
                sprint = distance > SPRINT_DISTANCE;
            }
        }
        boolean jump = go && (bot.horizontalCollision || bot.isInWater());
        keyPresses = new Input(go, false, false, false, jump, false, sprint);
        moveVector = go ? new Vec2(0, 1) : Vec2.ZERO;
    }
}
