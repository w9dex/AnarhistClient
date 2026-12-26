package dev.features.bots;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.event.events.TickEvent;
import baritone.api.event.events.WorldEvent;
import baritone.api.event.events.type.EventState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Baritone per bot session, like Britva (createForSession): every bot that follows gets its own Baritone instance.
 * Baritone ticks every instance against Minecraft.player, so {@link #filter} hides bot instances outside their own
 * context and shows only the bot's instance inside it; the bot's instance is then ticked from the bot's world tick
 * (inside its context). The bot's current path is drawn in your own world view.
 */
public final class BotBaritone {
    private static final BotBaritone INSTANCE = new BotBaritone();
    private static final Map<BotSession, Bot> bots = new ConcurrentHashMap<>();
    private static Boolean available;
    private static int tickCount;

    private static final class Bot {
        final IBaritone baritone;
        @Nullable ClientLevel level;

        Bot(IBaritone baritone) {
            this.baritone = baritone;
        }
    }

    private BotBaritone() {
    }

    public static void install() {
    }

    public static boolean available() {
        if (available == null) {
            try {
                Class.forName("baritone.api.BaritoneAPI");
                available = BaritoneAPI.getProvider() != null;
            } catch (Throwable t) {
                available = false;
            }
        }
        return available;
    }

    /** BaritoneProvider.getAllBaritones: only the bot's own instance inside its context, no bot instances outside. */
    public static List<IBaritone> filter(List<IBaritone> all) {
        if (bots.isEmpty()) return all;
        BotSession current = BotContext.current();
        if (current != null) {
            Bot bot = bots.get(current);
            return bot == null ? List.of() : List.of(bot.baritone);
        }
        return withoutBots(all);
    }

    private static List<IBaritone> withoutBots(List<IBaritone> all) {
        List<IBaritone> out = new ArrayList<>(all.size());
        outer:
        for (IBaritone b : all) {
            for (Bot bot : bots.values()) if (bot.baritone == b) continue outer;
            out.add(b);
        }
        return out;
    }

    /** "за мной": Baritone FollowProcess on the controlled player, pathing through the bot's own world. */
    public static boolean follow(BotSession session, boolean on) {
        if (!available()) return false;
        if (!on) {
            Bot bot = bots.get(session);
            if (bot == null) return true;
            // Every call on a bot instance runs inside the bot's context: its player context reads Minecraft.player,
            // which outside the context is YOUR player (cancelling there used to reset your rotation and keys).
            BotManager.get().runAs(session, () -> {
                try {
                    bot.baritone.getFollowProcess().cancel();
                    bot.baritone.getPathingBehavior().cancelEverything();
                    bot.baritone.getInputOverrideHandler().clearAllKeys();
                } catch (Throwable ignored) {
                }
                try {
                    BaritoneAPI.getProvider().destroyBaritone(bot.baritone);
                } catch (Throwable ignored) {
                }
            });
            // Removed from the map only after it left the provider, so it is never visible to your own ticks.
            bots.remove(session);
            return true;
        }
        LocalPlayer target = BotContext.foregroundPlayer();
        if (target == null) return false;
        UUID id = target.getUUID();
        Bot[] holder = new Bot[1];
        holder[0] = bots.get(session);
        if (holder[0] == null) {
            // Created and registered while hidden: the map entry exists before the instance can be ticked.
            IBaritone created = BaritoneAPI.getProvider().createBaritone(Minecraft.getInstance());
            holder[0] = new Bot(created);
            bots.put(session, holder[0]);
        }
        BotManager.get().runAs(session, () -> holder[0].baritone.getFollowProcess().follow(entity -> entity.getUUID().equals(id)));
        return true;
    }

    public static boolean following(BotSession session) {
        return bots.containsKey(session);
    }

    static void forget(BotSession session) {
        follow(session, false);
    }

    /** PRE half of the bot's Baritone tick; runs inside the bot's context before its player ticks. */
    static void preTick(BotSession session, LocalPlayer player) {
        Bot bot = bots.get(session);
        if (bot == null) return;
        ClientLevel level = Minecraft.getInstance().level;
        try {
            if (bot.level != level) {
                bot.baritone.getGameEventHandler().onWorldEvent(new WorldEvent(level, EventState.PRE));
                bot.baritone.getGameEventHandler().onWorldEvent(new WorldEvent(level, EventState.POST));
                bot.level = level;
            }
            bot.baritone.getGameEventHandler().onTick(new TickEvent(EventState.PRE, TickEvent.Type.IN, ++tickCount));
        } catch (Throwable t) {
            BotLog.debug(session.nickname(), "baritone tick failed: " + t);
        }
        // Baritone gives the keyboard back when it stops steering; a background bot must never read your keys.
        if (player.input instanceof KeyboardInput) player.input = new ClientInput();
    }

    static void postTick(BotSession session) {
        Bot bot = bots.get(session);
        if (bot == null) return;
        try {
            bot.baritone.getGameEventHandler().onPostTick(new TickEvent(EventState.POST, TickEvent.Type.IN, tickCount));
        } catch (Throwable t) {
            BotLog.debug(session.nickname(), "baritone post tick failed: " + t);
        }
    }

    /**
     * Baritone's render pass (paths, goals) for each bot instance, called where Baritone dispatches its own
     * (RETURN of LevelRenderer.render) with the same RenderEvent. It runs inside the bot's context, so Baritone's
     * LookBehavior and anything else reacting to the pass act on the bot's player, never on yours.
     */
    public static void renderBotPaths(net.minecraft.client.renderer.state.level.CameraRenderState camera) {
        if (bots.isEmpty() || BotContext.swapped()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Map.Entry<BotSession, Bot> entry : bots.entrySet()) {
            BotSession session = entry.getKey();
            ClientLevel botLevel = session.rawLevel();
            if (botLevel == null || session.isControlled() || !botLevel.dimension().equals(level.dimension())) continue;
            IBaritone baritone = entry.getValue().baritone;
            try {
                BotManager.get().runAs(session, () -> {
                    com.mojang.blaze3d.vertex.PoseStack pose = new com.mojang.blaze3d.vertex.PoseStack();
                    pose.mulPose(camera.viewRotationMatrix);
                    baritone.getGameEventHandler().onRenderPass(new baritone.api.event.events.RenderEvent(camera.cameraEntityPartialTicks, pose, camera.projectionMatrix));
                });
            } catch (Throwable t) {
                BotLog.debug(session.nickname(), "baritone render failed: " + t);
            }
        }
    }
}
