package dev.features.multi;

import dev.core.config.Accounts;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.Lang;
import dev.ui.kit.TextField;
import dev.ui.kit.Theme;
import dev.ui.menu.GlassScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class MultiAccountScreen extends GlassScreen {
    private static final float WIDTH = 380;
    private static final float ROW = 40;
    private static final float ROW_GAP = 5;
    private static final float LIST_HEIGHT = 5 * (ROW + ROW_GAP) - ROW_GAP;

    private final MultiAccount module;
    private final TextField chatField = new TextField(Lang.tr("Message from every account"), 256, c -> true);
    private String message = "";
    private int messageColor = Theme.LABEL;

    public MultiAccountScreen(MultiAccount module, @Nullable Screen parent) {
        super(Lang.tr("Multi Account"), parent);
        this.module = module;
        fields.add(chatField);
    }

    @Override
    protected float contentWidth() {
        return WIDTH;
    }

    @Override
    protected float contentHeight() {
        return 60 + LIST_HEIGHT + 12 + 30 + 12 + 26 + 12 + 26;
    }

    @Override
    protected void submit(TextField field) {
        if (field == chatField && !chatField.text.isBlank()) {
            module.chatAll(chatField.text);
            say(Lang.format("Sent from %d accounts", module.onlineCount()), GREEN);
            chatField.text = "";
        }
    }

    @Override
    protected void draw(Renderer2D r, float x, float y) {
        int online = module.onlineCount();
        int total = module.bots().size();
        String sub = online > 0
            ? online + " " + tr("of") + " " + total + " " + tr("online")
            : tr("Current:") + " " + Accounts.current();
        header(r, IconFont.HUD_USER, tr("Multi Account"), sub, Color.multiplyAlpha(theme.accent, 0.9f), x, y);

        float a = in(0.08f);

        // Bot list
        drawList(r, x, y + 55);

        // Connect all / Stop all buttons
        float by = y + 55 + LIST_HEIGHT + 12;
        float bw = (WIDTH - 8) / 2;
        float b = in(0.35f);
        button(r, "connect-all", x, by, bw, 30, IconFont.WIFI, tr("Connect all"), theme.accent, false, b, () -> {
            module.connectAll();
            say(tr("Connecting all bots..."), theme.accent);
        });
        button(r, "stop-all", x + bw + 8, by, bw, 30, IconFont.CROSS, tr("Stop all"), Theme.ERROR, false, b, () -> {
            module.disconnectAll();
            say(tr("All bots disconnected"), Theme.LABEL);
        });

        // Chat field
        float cy = by + 42;
        float sendW = 80;
        caption(r, tr("Chat from all accounts"), x, cy - 8, in(0.38f));
        field(r, chatField, x, cy, WIDTH - sendW - 6, 26, in(0.4f));
        button(r, "send-all", x + WIDTH - sendW, cy, sendW, 26, IconFont.GLOBE, tr("Everyone"), theme.accent, false, in(0.42f), () -> submit(chatField));

        // Status + back
        float sy = cy + 34;
        status(r, "message", fitText(message, 10, WIDTH - 100), messageColor, x + 2, sy, 10, in(0.15f), false);
        button(r, "back", x + WIDTH - 80, sy - 4, 80, 26, IconFont.ARROW, tr("Back"), theme.accent, false, in(0.45f), this::onClose);
    }

    private void drawList(Renderer2D r, float x, float top) {
        List<BotConnection> bots = module.bots();
        float e = in(0.15f) * (bots.isEmpty() ? 1 : 0);
        if (e > 0.01f) {
            r.rect(x, top, WIDTH, ROW * 2, RADIUS, Color.multiplyAlpha(PLATE, 0.6f * e));
            r.centeredText(Theme.MEDIUM, tr("No accounts. Add nicks in Account Manager first"), x + WIDTH / 2,
                Theme.textY(Theme.MEDIUM, 10, top + ROW), 10, Color.multiplyAlpha(Theme.MUTED, e));
        }

        float content = bots.size() * (ROW + ROW_GAP) - (bots.isEmpty() ? 0 : ROW_GAP);
        float offset = beginList(r, x, top, WIDTH, LIST_HEIGHT, Math.max(0, content));

        BotConnection selected = module.selected();
        for (int i = 0; i < bots.size(); i++) {
            BotConnection bot = bots.get(i);
            float cy = i * (ROW + ROW_GAP);
            boolean isSel = bot == selected;
            card(r, bot, isSel, i, x, top + cy - offset, in(0.15f + Math.min(i, 8) * 0.04f));
        }
        endList(r);
    }

    private void card(Renderer2D r, BotConnection bot, boolean selected, int index, float x, float y, float in) {
        float fade = edgeFade(y, ROW);
        float alpha = in * fade;
        if (alpha <= 0.01f) return;
        boolean inList = overList();

        r.pushAlpha(alpha);

        // Card background
        float h = hover("bot:" + bot.name, inList && over(x, y, WIDTH, ROW));
        r.rect(x, y, WIDTH, ROW, RADIUS, Color.lerp(PLATE, PLATE_HOVER, h));
        if (selected) {
            r.outline(x, y, WIDTH, ROW, RADIUS, 1.2f, Color.multiplyAlpha(theme.accent, 0.6f));
        }

        // User icon
        int stateColor = switch (bot.state()) {
            case PLAY -> GREEN;
            case CONNECTING, LOGIN, CONFIGURATION -> YELLOW;
            case DISCONNECTED -> Theme.ERROR;
            default -> Theme.MUTED;
        };
        r.rect(x + 6, y + 8, 24, 24, 8, Color.multiplyAlpha(stateColor, 0.15f));
        r.icon(IconFont.USER, x + 18, y + 20, 11, stateColor, ICON_WEIGHT);

        // Name
        r.text(Theme.BOLD, bot.name, x + 38, Theme.textY(Theme.BOLD, 12, y + 14), 12, Color.WHITE);

        // Status text
        String statusText = switch (bot.state()) {
            case IDLE -> tr("Idle");
            case CONNECTING -> tr("Connecting...");
            case LOGIN -> tr("Logging in...");
            case CONFIGURATION -> tr("Configuring...");
            case PLAY -> String.format("%.0f HP  %d ms", bot.health, bot.ping);
            case DISCONNECTED -> bot.disconnectReason() != null ? bot.disconnectReason() : tr("Disconnected");
        };
        float maxStatusW = 160;
        r.text(Theme.MEDIUM, fitText(statusText, 9, maxStatusW), x + 38, Theme.textY(Theme.MEDIUM, 9, y + 28), 9,
            Color.multiplyAlpha(Theme.LABEL, 0.8f));

        // HP bar (when online)
        if (bot.state() == BotConnection.State.PLAY) {
            float barX = x + 38;
            float barW = 80;
            float barH = 3;
            float barY = y + 34;
            float hpFrac = Math.clamp(bot.health / 20f, 0, 1);
            r.rect(barX, barY, barW, barH, 1.5f, Color.withAlpha(Color.WHITE, 0.08f));
            int barColor = hpFrac > 0.5f ? GREEN : hpFrac > 0.25f ? YELLOW : Theme.ERROR;
            r.rect(barX, barY, barW * hpFrac, barH, 1.5f, Color.multiplyAlpha(barColor, 0.7f));
        }

        // Action buttons on right
        float btnW = 30;
        float btnH = 24;
        float btnY = y + (ROW - btnH) / 2;

        if (bot.isOnline()) {
            // Disconnect button
            float dx = x + WIDTH - btnW - 6;
            float dh = hover("dc:" + bot.name, inList && over(dx, btnY, btnW, btnH));
            r.rect(dx, btnY, btnW, btnH, 7, Color.lerp(0x11FF6B6B, 0x33FF6B6B, dh));
            r.icon(IconFont.CROSS, dx + btnW / 2, btnY + btnH / 2, 9, Color.lerp(Color.withAlpha(Theme.ERROR, 0.7f), Theme.ERROR, dh), ICON_WEIGHT);
            if (inList && fade > 0.5f) region(dx, btnY, btnW, btnH, "dc:" + bot.name, () -> {
                module.disconnectBot(bot);
                say(Lang.format("Disconnected %s", bot.name), Theme.LABEL);
            });

            // Select button
            float sx = dx - btnW - 4;
            float sh = hover("sel:" + bot.name, inList && over(sx, btnY, btnW, btnH));
            float selLit = selected ? 1 : 0;
            int selColor = Color.lerp(Color.withAlpha(Color.WHITE, 0.1f), Color.multiplyAlpha(theme.accent, 0.25f), Math.max(sh, selLit));
            r.rect(sx, btnY, btnW, btnH, 7, selColor);
            r.icon(IconFont.HUD_BOLT, sx + btnW / 2, btnY + btnH / 2, 10,
                Color.lerp(Color.withAlpha(Color.WHITE, 0.5f), Theme.icon(theme.accent), Math.max(sh, selLit)), ICON_WEIGHT);
            if (inList && fade > 0.5f) region(sx, btnY, btnW, btnH, "sel:" + bot.name, () -> {
                module.selectBot(index);
                say(Lang.format("Selected %s", bot.name), theme.accent);
            });
        } else {
            // Connect button
            float cx = x + WIDTH - btnW - 6;
            float ch = hover("cn:" + bot.name, inList && over(cx, btnY, btnW, btnH));
            boolean canConnect = bot.state() == BotConnection.State.IDLE || bot.state() == BotConnection.State.DISCONNECTED;
            r.rect(cx, btnY, btnW, btnH, 7, Color.lerp(Color.withAlpha(Color.WHITE, 0.06f), Color.multiplyAlpha(theme.accent, 0.2f), ch));
            r.icon(IconFont.WIFI, cx + btnW / 2, btnY + btnH / 2, 10,
                Color.lerp(Color.withAlpha(Color.WHITE, canConnect ? 0.5f : 0.25f), Theme.icon(theme.accent), ch), ICON_WEIGHT);
            if (canConnect && inList && fade > 0.5f) region(cx, btnY, btnW, btnH, "cn:" + bot.name, () -> {
                module.connectBot(bot);
                say(Lang.format("Connecting %s...", bot.name), YELLOW);
            });
        }

        r.popAlpha();
    }

    private void say(String text, int color) {
        message = text;
        messageColor = color;
    }
}
