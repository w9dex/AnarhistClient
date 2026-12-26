package dev.features.bots.ui;

import dev.boot.Ruhtles;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.core.event.game.TickEvent;
import dev.core.event.render.RenderOverlayEvent;
import dev.features.bots.BotContext;
import dev.features.bots.BotManager;
import dev.features.bots.BotSession;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-bot chat tabs at the top-left of the chat screen (Britva BotChatTabs): the selected tab shows that account's own
 * chat in the vanilla chat, and whatever is typed is sent by that account. The highlight slides between tabs and the
 * other account's chat fades in. Closing the chat puts the controlled account's chat back.
 */
public final class BotChatTabs {
    private static final float TAB_HEIGHT = 13;
    private static final float TAB_GAP = 3;
    private static final float MAX_TAB_WIDTH = 96;
    private static final float FONT = 7;
    private static final float SWITCH_FADE = 0.18f;
    private static final BotChatTabs INSTANCE = new BotChatTabs();

    private static @Nullable BotSession selected;
    private static @Nullable ChatComponent ownChat;
    private static final List<Tab> tabs = new ArrayList<>();
    private static long lastFrame;
    private static long lastTrace;
    private static long switchedAt;
    private static float highlightX;
    private static float highlightW;

    private record Tab(BotSession session, float x, float y, float w, float h) {
    }

    private BotChatTabs() {
    }

    public static void install() {
        Ruhtles.EVENT_BUS.subscribe(INSTANCE);
    }

    /** The account that receives what is typed in chat, or null for the controlled one. */
    public static @Nullable BotSession selected() {
        return selected;
    }

    /** Back to the controlled account's own chat (before control switches and when the chat closes). */
    public static void reset() {
        highlightW = 0;
        if (ownChat != null && !BotContext.swapped()) BotContext.showChat(ownChat);
        ownChat = null;
        selected = null;
        tabs.clear();
    }

    private static void select(BotSession session) {
        switchedAt = System.nanoTime();
        BotManager manager = BotManager.get();
        if (ownChat == null) ownChat = BotContext.visibleChat();
        if (session == manager.controlled() || session.chat() == null) {
            BotContext.showChat(ownChat);
            selected = null;
        } else {
            BotContext.showChat(session.chat());
            selected = session;
        }
    }

    private static boolean active() {
        // Shown whenever another account runs: bots in the background, or you play a bot while the main one waits.
        return Minecraft.getInstance().gui.screen() instanceof ChatScreen && BotManager.get().sessions().size() > 1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!active() && (ownChat != null || selected != null)) reset();
        if (selected != null && !BotManager.get().sessions().contains(selected)) reset();
    }

    /** Drawn last in the overlay pass so nothing (HUD, other overlays) covers the tabs. */
    @EventHandler(priority = EventPriority.LOWEST)
    private void onRender(RenderOverlayEvent event) {
        tabs.clear();
        boolean chat = Minecraft.getInstance().gui.screen() instanceof ChatScreen;
        if (chat && System.currentTimeMillis() - lastTrace > 3000) {
            lastTrace = System.currentTimeMillis();
            dev.lib.Trace.log("bots", "chat tabs: sessions=" + BotManager.get().sessions().size() + " bots=" + BotManager.get().hasBots());
        }
        if (!active()) return;
        Renderer2D r = event.renderer;
        boolean shadow = r.textShadow;
        r.textShadow = false;
        BotManager manager = BotManager.get();
        float x = 2;
        float y = tabsY(r.height());
        BotSession shown = selected != null ? selected : manager.controlled();
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        float k = 1 - (float) Math.exp(-dt * 18);
        float targetX = -1;
        float targetW = 0;
        List<float[]> boxes = new ArrayList<>();
        for (BotSession session : manager.sessions()) {
            String label = session.nickname() + (session.isControlled() ? " *" : "");
            float w = Math.min(MAX_TAB_WIDTH, Theme.MEDIUM.width(label, FONT) + 12);
            boolean over = event.mouseX >= x && event.mouseX < x + w && event.mouseY >= y && event.mouseY < y + TAB_HEIGHT;
            r.rect(x, y, w, TAB_HEIGHT, 3.5f, over ? 0xAA1A1A1E : 0x99000000);
            if (session == shown) {
                targetX = x;
                targetW = w;
            }
            boxes.add(new float[] { x, w });
            tabs.add(new Tab(session, x, y, w, TAB_HEIGHT));
            x += w + TAB_GAP;
        }
        if (targetX >= 0) {
            if (highlightW <= 0) {
                highlightX = targetX;
                highlightW = targetW;
            }
            highlightX += (targetX - highlightX) * k;
            highlightW += (targetW - highlightW) * k;
            r.rect(highlightX, y, highlightW, TAB_HEIGHT, 3.5f, Color.multiplyAlpha(Theme.accentNow(), 0.55f));
        }
        for (int i = 0; i < tabs.size(); i++) {
            BotSession session = tabs.get(i).session();
            String label = session.nickname() + (session.isControlled() ? " *" : "");
            float[] box = boxes.get(i);
            boolean on = session == shown;
            int text = session.isInGame() ? (on ? Color.WHITE : 0xCCFFFFFF) : 0x88FFFFFF;
            r.text(Theme.MEDIUM, fit(label, box[1] - 12), box[0] + 6, Theme.textY(Theme.MEDIUM, FONT, y + TAB_HEIGHT / 2), FONT, text);
        }
        // The other account's chat fades in over the old one after a tab switch.
        float since = (now - switchedAt) / 1.0e9f;
        if (switchedAt != 0 && since < SWITCH_FADE) {
            float a = 1 - since / SWITCH_FADE;
            float chatTop = chatTop(r.height());
            float chatWidth = (float) (ChatComponent.getWidth(Minecraft.getInstance().options.chatWidth().get()) * Minecraft.getInstance().options.chatScale().get()) + 8;
            r.rect(0, chatTop, chatWidth, r.height() - 40 - chatTop, 0, Color.withAlpha(Color.BLACK, 0.55f * a));
        }
        r.textShadow = shadow;
    }

    /**
     * Top of the vanilla chat box: it ends 40 px above the screen bottom (over the input line) and is one focused page
     * of lines tall (lines per page × line height with spacing × chat scale).
     */
    private static float chatTop(float screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        ChatComponent chat = mc.gui.hud.getChat();
        double scale = mc.options.chatScale().get();
        double spacing = mc.options.chatLineSpacing().get();
        double lineHeight = 9.0 * (spacing + 1.0);
        float height = (float) (chat.getLinesPerPage() * lineHeight * scale);
        return screenHeight - 40 - height;
    }

    /** The tabs sit right above the chat box, left-aligned with it. */
    private static float tabsY(float screenHeight) {
        return Math.max(2, chatTop(screenHeight) - TAB_HEIGHT - 3);
    }

    private static String fit(String text, float width) {
        if (Theme.MEDIUM.width(text, FONT) <= width) return text;
        String cut = text;
        while (cut.length() > 1 && Theme.MEDIUM.width(cut + "..", FONT) > width) cut = cut.substring(0, cut.length() - 1);
        return cut + "..";
    }

    /** ChatScreen.mouseClicked: true when a tab took the click. */
    public static boolean click(double mouseX, double mouseY) {
        if (!active()) return false;
        for (Tab tab : tabs) {
            if (mouseX >= tab.x() && mouseX < tab.x() + tab.w() && mouseY >= tab.y() && mouseY < tab.y() + tab.h()) {
                select(tab.session());
                return true;
            }
        }
        return false;
    }

    /** ChatScreen.handleChatInput: true when the line was sent by the selected bot instead. */
    public static boolean send(String message) {
        BotSession target = selected;
        if (target == null || message == null || message.isBlank()) return false;
        if (message.startsWith(dev.core.command.CommandManager.PREFIX)) return false;
        if (!BotManager.get().sessions().contains(target) || target.isControlled()) return false;
        Minecraft.getInstance().gui.hud.getChat().addRecentChat(message);
        BotManager.get().say(target, message);
        return true;
    }
}
