package dev.features.bots;

import dev.mixin.bots.BotCameraAccessor;
import dev.mixin.bots.BotGuiAccessor;
import dev.mixin.bots.BotHudAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * The context swap from Britva's BotSessionManager (enterSessionContext / restoreSessionContext): while a background
 * session handles a packet or ticks, Minecraft's level, player, game mode, camera, screen, chat and boss bars are
 * that session's; afterwards whatever the code changed is stored back into the session and the foreground returns.
 */
public final class BotContext {
    private static int depth;
    private static @Nullable BotSession session;
    private static @Nullable ClientLevel foregroundLevel;
    private static @Nullable LocalPlayer foregroundPlayer;
    private static @Nullable MultiPlayerGameMode foregroundGameMode;

    private BotContext() {
    }

    record Snapshot(BotSession session, @Nullable ClientLevel level, @Nullable LocalPlayer player, @Nullable MultiPlayerGameMode gameMode,
                    @Nullable Entity camera, @Nullable Screen screen, ChatComponent chat, BossHealthOverlay boss) {
    }

    /** True while a background session is swapped in (on the game thread). */
    public static boolean swapped() {
        return depth > 0;
    }

    /**
     * True on the game thread while a background session is swapped in. Client events are not posted then, so
     * modules never act on a bot's player or world (Britva shouldDispatchListener: background sessions own no modules).
     */
    public static boolean muted() {
        return depth > 0 && Minecraft.getInstance().isSameThread();
    }

    public static @Nullable BotSession current() {
        return depth > 0 ? session : null;
    }

    public static @Nullable LocalPlayer foregroundPlayer() {
        return depth > 0 ? foregroundPlayer : Minecraft.getInstance().player;
    }

    public static @Nullable ClientLevel foregroundLevel() {
        return depth > 0 ? foregroundLevel : Minecraft.getInstance().level;
    }

    public static @Nullable MultiPlayerGameMode foregroundGameMode() {
        return depth > 0 ? foregroundGameMode : Minecraft.getInstance().gameMode;
    }

    private static BotCameraAccessor camera(Minecraft mc) {
        return (BotCameraAccessor) mc.gameRenderer.mainCamera();
    }

    private static BotHudAccessor hud(Minecraft mc) {
        return (BotHudAccessor) mc.gui.hud;
    }

    private static BotGuiAccessor gui(Minecraft mc) {
        return (BotGuiAccessor) mc.gui;
    }

    static Snapshot enter(BotSession target) {
        Minecraft mc = Minecraft.getInstance();
        Snapshot snapshot = new Snapshot(target, mc.level, mc.player, mc.gameMode, camera(mc).ruhtles$botEntity(), gui(mc).ruhtles$botScreen(),
            hud(mc).ruhtles$botChat(), hud(mc).ruhtles$botBossOverlay());
        if (depth == 0) {
            foregroundLevel = mc.level;
            foregroundPlayer = mc.player;
            foregroundGameMode = mc.gameMode;
        }
        mc.level = target.level;
        mc.player = target.player;
        mc.gameMode = target.gameMode;
        camera(mc).ruhtles$setBotEntity(target.camera);
        gui(mc).ruhtles$setBotScreen(target.screen);
        if (target.chat != null) hud(mc).ruhtles$setBotChat(target.chat);
        if (target.bossOverlay != null) hud(mc).ruhtles$setBotBossOverlay(target.bossOverlay);
        session = target;
        depth++;
        BotModuleSettings.enter(target);
        return snapshot;
    }

    static void restore(Snapshot snapshot) {
        BotModuleSettings.restore();
        Minecraft mc = Minecraft.getInstance();
        BotSession target = snapshot.session();
        target.processedPackets++;
        if (target.player == null && mc.player != null) {
            target.playerReadyAt = System.currentTimeMillis();
            BotLog.debug(target.nickname(), "world and player received");
        }
        target.level = mc.level;
        target.player = mc.player;
        target.gameMode = mc.gameMode;
        target.camera = camera(mc).ruhtles$botEntity();
        target.screen = gui(mc).ruhtles$botScreen();

        mc.level = snapshot.level();
        mc.player = snapshot.player();
        mc.gameMode = snapshot.gameMode();
        camera(mc).ruhtles$setBotEntity(snapshot.camera());
        gui(mc).ruhtles$setBotScreen(snapshot.screen());
        hud(mc).ruhtles$setBotChat(snapshot.chat());
        hud(mc).ruhtles$setBotBossOverlay(snapshot.boss());
        depth--;
        if (depth == 0) {
            session = null;
            foregroundLevel = null;
            foregroundPlayer = null;
            foregroundGameMode = null;
        }
    }

    /** Gui.setScreen of a background session: only that session's screen changes, the visible one stays. */
    public static void setBackgroundScreen(@Nullable Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        Screen old = gui(mc).ruhtles$botScreen();
        if (old == screen) return;
        if (old != null) {
            try {
                old.removed();
            } catch (Throwable t) {
                BotLog.debug(String.valueOf(session == null ? "?" : session.nickname()), "background screen removed() failed: " + t);
            }
        }
        gui(mc).ruhtles$setBotScreen(screen);
        if (screen != null) {
            try {
                screen.added();
                screen.init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            } catch (Throwable t) {
                BotLog.debug(String.valueOf(session == null ? "?" : session.nickname()), "background screen init failed: " + t);
            }
        }
    }

    /** Minecraft.setCameraEntity of a background session. */
    public static void setBackgroundCamera(@Nullable Entity entity) {
        camera(Minecraft.getInstance()).ruhtles$setBotEntity(entity);
    }

    /**
     * Puts a session's chat and boss bars into the shared Hud for a control switch and points the camera at its player.
     * The visible screen is NOT swapped: whatever is open (ClickGUI, pause menu) stays open and keeps its lifecycle, and
     * a screen the bot opened in the background (loading screen, leftover menu) is dropped instead of being shown
     * half-initialised, which used to leave the mouse ungrabbed and the movement keys dead.
     */
    static void installView(BotSession target) {
        Minecraft mc = Minecraft.getInstance();
        if (target.chat != null) hud(mc).ruhtles$setBotChat(target.chat);
        if (target.bossOverlay != null) hud(mc).ruhtles$setBotBossOverlay(target.bossOverlay);
        Screen stale = target.screen;
        target.screen = null;
        if (stale != null) {
            try {
                stale.removed();
            } catch (Throwable ignored) {
            }
        }
        camera(mc).ruhtles$setBotEntity(target.player);
        target.camera = target.player;
    }

    /** Stores chat and boss bars into the session that is leaving control; the open screen belongs to you, not to it. */
    static void captureView(BotSession target) {
        Minecraft mc = Minecraft.getInstance();
        target.screen = null;
        target.chat = hud(mc).ruhtles$botChat();
        target.bossOverlay = hud(mc).ruhtles$botBossOverlay();
        target.camera = target.player;
    }

    public static ChatComponent visibleChat() {
        return hud(Minecraft.getInstance()).ruhtles$botChat();
    }

    public static void showChat(ChatComponent chat) {
        hud(Minecraft.getInstance()).ruhtles$setBotChat(chat);
    }
}
