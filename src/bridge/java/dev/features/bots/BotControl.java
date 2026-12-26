package dev.features.bots;

import dev.mixin.bots.BotMinecraftAccessor;
import dev.mixin.client.MinecraftUserAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;

/**
 * Swapping control between sessions (Britva switchControlTo / applyControlSwitch): the chosen session's world and
 * player become Minecraft's, the previous one keeps running in the background.
 */
public final class BotControl {
    private BotControl() {
    }

    /** Checks readiness now and swaps on the next game-thread task. */
    public static boolean switchTo(BotSession session) {
        if (session == null) return false;
        BotManager manager = BotManager.get();
        if (session == manager.controlled()) {
            BotLog.say("Already playing as " + session.nickname());
            return true;
        }
        if (!ready(session)) {
            BotLog.say(session.nickname() + " has not loaded in yet");
            return false;
        }
        Minecraft.getInstance().execute(() -> {
            if (session != manager.controlled() && !apply(session)) BotLog.say(session.nickname() + " is not ready");
        });
        return true;
    }

    static boolean ready(BotSession session) {
        return session.isConnected() && session.rawPlayer() != null && session.rawLevel() != null && session.rawGameMode() != null;
    }

    /** The swap itself. Must run on the game thread outside any background context. */
    static boolean apply(BotSession session) {
        Minecraft mc = Minecraft.getInstance();
        BotManager manager = BotManager.get();
        if (BotContext.swapped() || !ready(session)) return false;
        BotSession previous = manager.controlled();
        if (previous == session) return true;
        dev.features.bots.ui.BotChatTabs.reset();
        if (previous != null) {
            previous.level = mc.level;
            previous.player = mc.player;
            previous.gameMode = mc.gameMode;
            BotContext.captureView(previous);
            previous.controlled = false;
            if (previous.player != null) previous.player.input = new ClientInput();
        }
        manager.setControlled(session);
        if (session.follow) session.setFollow(false);
        session.controlled = true;
        mc.player = session.player;
        mc.gameMode = session.gameMode;
        mc.level = session.level;
        // One renderer reset per swap; a short fade from black hides the rebuild of the new world.
        BotSwapFade.start();
        ((BotMinecraftAccessor) mc).ruhtles$updateLevelInEngines(session.level);
        BotContext.installView(session);
        if (session.player != null) session.player.input = new KeyboardInput(mc.options);
        // Key states of the previous player must not stick: re-read every key from the keyboard, and take the mouse
        // back when no screen is open.
        net.minecraft.client.KeyMapping.releaseAll();
        net.minecraft.client.KeyMapping.setAll();
        if (mc.gui.screen() == null && !mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
        ((MinecraftUserAccessor) mc).ruhtles$setUser(session.user());
        if (previous != null) previous.sendClientInformation();
        session.sendClientInformation();
        dev.lib.Trace.log("bots", "control: " + (previous == null ? "-" : previous.nickname()) + " -> " + session.nickname());
        BotLog.say("Control: " + session.nickname());
        return true;
    }
}
