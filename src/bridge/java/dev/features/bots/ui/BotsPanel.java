package dev.features.bots.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.core.config.Profile;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.module.setting.Setting;
import dev.features.bots.BotControl;
import dev.features.bots.BotLog;
import dev.features.bots.BotManager;
import dev.features.bots.BotModuleSettings;
import dev.features.bots.BotModules;
import dev.features.bots.BotSession;
import dev.features.bots.BotStats;
import dev.features.bots.store.BotAccount;
import dev.features.bots.store.BotAccountStore;
import dev.game.net.proxy.ProxyEntry;
import dev.game.net.proxy.Proxies;
import dev.gfx.canvas.Icon;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Spring;
import dev.ui.kit.TextField;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import dev.ui.kit.component.Component;
import dev.ui.kit.component.Components;
import dev.ui.kit.component.SliderComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BotsPanel {
    static final float SIDEBAR = 63;
    static final float MAIN = 665;
    static final float WIDTH = SIDEBAR + MAIN;
    static final float HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float[] ICON_TABS = { 190, 236 };
    private static final float ICON_MODULES = 300;
    private static final float AVATAR_Y = 459;
    private static final float PAD = 24;
    private static final float TOP = 84;
    private static final float GAP = 12;
    private static final float LIST_WIDTH = 214;
    private static final float ROW_HEIGHT = 46;
    private static final float HEAD_SIZE = 26;
    private static final float BUTTON_HEIGHT = 30;
    private static final float BOX_HEIGHT = 172;
    private static final float CHAT_LINE = 11;
    private static final float CHAT_SIZE = 9;
    private static final float INPUT_HEIGHT = 22;
    private static final float BOX_TAB = 20;
    private static final int BOX_CHAT = 0;
    private static final int BOX_PREVIEW = 1;
    private static final float MODULE_HEIGHT = 36;
    private static final float SLOT = 38;
    private static final float SLOT_GAP = 4;
    private static final float INV_SLOT = 52;
    private static final float INV_GAP = 5;
    private static final float INV_SECTION = 12;
    private static final float POPOVER_WIDTH = 300;
    private static final float DIALOG_WIDTH = 340;
    private static final float DIALOG_HEIGHT = 252;
    private static final float FIELD_HEIGHT = 34;
    private static final int PROXY_VISIBLE = 5;
    private static final long PREVIEW_MILLIS = 10_000;
    private static final long DOUBLE_CLICK_MS = 350;
    private static final long CONFIRM_MS = 3000;
    private static final int RED = 0xFFFF4D5E;
    private static final int GREEN = 0xFF5AD27A;
    private static final int YELLOW = 0xFFFFC94A;
    private static final int ROW = 0xFF0E0E10;
    private static final int ROW_HOVER = 0xFF17171A;

    public static final int NONE = 0;
    static final int HANDLED = 1;
    public static final int BACK = 2;
    public static final int DRAG = 3;

    static final int BOTS = 0;
    static final int INVENTORY = 1;

    private record Hit(float x, float y, float w, float h, String key, Runnable action) {
    }

    private record Entry(String name, @Nullable BotSession session) {
    }

    private record RowMenu(String name, float x, float y) {
    }

    private record SlotMenu(BotSession session, int index, float x, float y) {
    }

    private final Map<String, Animation> anims = new HashMap<>();
    private final Map<String, Spring> presses = new HashMap<>();
    private final Map<String, List<Component<?>>> moduleComponents = new HashMap<>();
    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> rightHits = new ArrayList<>();
    private record InvSlot(int index, float x, float y) {
    }
    private final List<InvSlot> invSlots = new ArrayList<>();
    private final float[] invCard = new float[4];
    private @Nullable BotSession invSession;
    private @Nullable ItemStack tooltipStack;
    private int dragFrom = -1;
    private float lastMouseX;
    private float lastMouseY;
    private List<Hit> lastHits = List.of();
    private List<Hit> lastRightHits = List.of();
    private final Animation[] pages = { new Animation(1), new Animation(0) };
    private final Spring blob = new Spring(ICON_TABS[0]);
    private final Spring iconBounce = new Spring(0);
    private final TextSwap subtitle = new TextSwap();
    private final Animation listScroll = new Animation(0);
    private final Animation health = new Animation(0);
    private final Animation hotbarSelection = new Animation(0);
    private final Animation preview = new Animation(0);
    private final Animation rowMenuIn = new Animation(0);
    private final Animation slotMenuIn = new Animation(0);
    private final Animation settingsIn = new Animation(0);
    private final Animation dialogIn = new Animation(0);
    private final Animation proxyIn = new Animation(0);
    private final Animation proxyScroll = new Animation(0);
    private final TextField nick = new TextField("Account nick", 16,
        c -> (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_');
    private final TextField password = new TextField("Password (optional)", 64, c -> c > 32 && c != 127);
    private final TextField chatInput = new TextField("Message or /command", 256, c -> c >= 32 && c != 127);

    {
        nick.outlined = false;
        password.outlined = false;
        chatInput.outlined = false;
    }
    private final BotChatBox chatBox = new BotChatBox();
    private final Animation[] boxPages = { new Animation(1), new Animation(0) };
    private final Spring boxBlob = new Spring(0);
    private final Animation chatScroll = new Animation(0);
    private int boxMode = BOX_CHAT;
    private int lastBoxMode = BOX_CHAT;
    private float chatScrollTarget;
    private float chatMax;
    private final float[] chatArea = new float[4];
    private final BotViewRenderer view = new BotViewRenderer();
    private final ItemStackRenderState itemState = new ItemStackRenderState();
    private final RandomSource itemRandom = RandomSource.create();

    private int tab = BOTS;
    private int lastTab = BOTS;
    private @Nullable BotSession selected;
    private @Nullable String selectedIdle;
    private long lastClickAt;
    private float listScrollTarget;
    private @Nullable RowMenu rowMenu;
    private @Nullable String pendingDelete;
    private long pendingAt;
    private @Nullable SlotMenu slotMenu;
    private @Nullable Module settingsModule;
    private @Nullable String settingsOwner;
    private float settingsX;
    private float settingsY;
    private float settingsHeight;
    private boolean dialogOpen;
    private @Nullable String editing;
    private String proxyChoice = "";
    private boolean proxyOpen;
    private float proxyScrollTarget;
    private float proxyX;
    private float proxyY;
    private float proxyW;
    private float proxyH;
    private long previewUntil;
    private @Nullable BotSession previewSession;
    private @Nullable BotSession hotbarSession;
    private float hotbarX;
    private float hotbarY;
    private boolean back;
    private boolean componentUsed;
    private float x;
    private float y;

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + HEIGHT;
    }

    public void popIcon() {
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    private float animate(GuiContext context, String key, boolean on) {
        return context.animate(anims.computeIfAbsent(key, k -> new Animation(on ? 1 : 0)), on ? 1 : 0, 1.3f);
    }

    private float pressed(GuiContext context, String key) {
        return context.spring(presses.computeIfAbsent(key, k -> new Spring(0)), 0, 600, 14);
    }

    private static boolean hovered(GuiContext context, float hx, float hy, float w, float h) {
        return context.hoverAllowed && context.isHovered(hx, hy, w, h);
    }

    private void hit(float hx, float hy, float w, float h, String key, Runnable action) {
        hits.add(new Hit(hx, hy, w, h, key, action));
    }

    private static String tr(String key) {
        return Lang.tr(key);
    }

    private boolean popoverOpen() {
        return dialogOpen || rowMenu != null || slotMenu != null || settingsModule != null;
    }

    public void render(GuiContext context, float x, float y, float appear, float fade) {
        this.x = x;
        this.y = y;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        hits.clear();
        rightHits.clear();
        hotbarSession = null;
        BotManager manager = BotManager.get();
        manager.ensurePrimary();
        List<Entry> entries = entries(manager);
        keepSelection(manager);

        r.outerShadow(x, y, WIDTH, HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Theme.GLASS_SHADOW);
        if (theme.glass && fade > 0.02f) r.blur(x, y, SIDEBAR + RADIUS, HEIGHT, RADIUS, Theme.GLASS_BLUR * fade);

        boolean allowed = context.hoverAllowed;
        if (popoverOpen()) context.hoverAllowed = false;
        renderMain(context, r, theme, appear, entries);
        r.rect(x, y, SIDEBAR, HEIGHT, RADIUS, 0, 0, RADIUS, theme.glass ? Theme.GLASS : 0xFF0B0B0D);
        renderSidebar(context, r, appear);
        context.hoverAllowed = allowed;

        if (rowMenu != null) renderRowMenu(context, r, theme);
        if (slotMenu != null) renderSlotMenu(context, r, theme);
        if (settingsModule != null) renderSettings(context, r);
        if (dialogOpen) renderDialog(context, r, theme);
        else {
            renderStackTooltip(context, r);
            renderCarried(context, r);
        }
        lastMouseX = context.mouseX;
        lastMouseY = context.mouseY;
        lastHits = new ArrayList<>(hits);
        lastRightHits = new ArrayList<>(rightHits);
    }

    private static List<Entry> entries(BotManager manager) {
        List<Entry> entries = new ArrayList<>();
        for (BotSession session : manager.sessions()) entries.add(new Entry(session.nickname(), session));
        for (BotAccount account : BotAccountStore.all()) {
            if (manager.find(account.nickname) == null) entries.add(new Entry(account.nickname, null));
        }
        return entries;
    }

    private void keepSelection(BotManager manager) {
        if (selected != null && !manager.sessions().contains(selected)) selected = null;
        if (selectedIdle != null && (BotAccountStore.find(selectedIdle) == null || manager.find(selectedIdle) != null)) {
            BotSession started = manager.find(selectedIdle);
            selectedIdle = null;
            if (started != null) selected = started;
        }
        if (selected == null && selectedIdle == null && !manager.sessions().isEmpty()) {
            selected = manager.controlled() != null ? manager.controlled() : manager.sessions().get(0);
        }
    }

    private void renderSidebar(GuiContext context, Renderer2D r, float appear) {
        float logoIn = Animation.easeOutBack(Animation.stagger(appear, 0.05f, 0.6f));
        float logoX = x + 32;
        float logoY = y + 33;
        r.push();
        r.translate(logoX, logoY);
        r.scale(logoIn, logoIn);
        r.translate(-logoX, -logoY);
        Icons.logo(r, logoX, logoY, 20, Color.WHITE);
        r.pop();

        float centerX = x + SIDEBAR / 2;
        float bounce = context.spring(iconBounce, 0, 420, 14);
        float blobY = context.spring(blob, ICON_TABS[tab], 260, 22);
        float stretch = Math.min(Math.abs(blob.velocity()) * 0.02f, 10);
        float blobIn = Animation.easeOutBack(Animation.stagger(appear, 0.1f, 0.5f));
        if (blobIn > 0.01f) r.rect(centerX - 18 * blobIn, y + blobY - 18 * blobIn - stretch / 2, 36 * blobIn, 36 * blobIn + stretch, 11, 0x14FFFFFF);
        for (int i = 0; i < ICON_TABS.length; i++) {
            int index = i;
            float iconY = y + ICON_TABS[i];
            boolean over = hovered(context, centerX - 19, iconY - 19, 38, 38);
            float in = Animation.easeOutBack(Animation.stagger(appear, 0.12f + i * 0.05f, 0.5f));
            float hover = animate(context, "tab:" + i, over);
            float press = pressed(context, "tab:" + i);
            float selection = Animation.clamp01(1 - Math.abs(blobY - ICON_TABS[i]) / 46);
            float size = 13 * in * (1 + hover * 0.1f - press * 0.08f + (i == tab ? bounce * 0.05f : 0));
            if (size > 0.01f) {
                int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(selection, hover * 0.8f)));
                r.icon(i == BOTS ? IconFont.FILL_PLAYER : IconFont.FILL_SHIRT, centerX, iconY, size, color);
            }
            if (over) context.tooltip(tr(i == BOTS ? "Bots" : "Inventory"), tr(i == BOTS ? "Accounts, actions and modules of the bots" : "The items of the bot, drag them like in a real inventory"));
            hit(centerX - 19, iconY - 19, 38, 38, "tab:" + i, () -> selectTab(index));
        }
        float lineIn = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        r.rect(centerX - 10 * lineIn, y + (ICON_TABS[1] + ICON_MODULES) / 2, 20 * lineIn, 1, 0.5f, 0x14FFFFFF);

        boolean overModules = hovered(context, centerX - 19, y + ICON_MODULES - 19, 38, 38);
        float hover = animate(context, "modules", overModules);
        float press = pressed(context, "modules");
        float modulesIn = Animation.easeOutBack(Animation.stagger(appear, 0.18f, 0.5f));
        float size = 13 * modulesIn * (1 + hover * 0.1f - press * 0.08f);
        if (size > 0.01f) Icons.grid(r, centerX, y + ICON_MODULES, size * 0.85f, Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.45f * hover)));
        if (overModules) context.tooltip(tr("Modules"), tr("Back to the menu, or swipe up outside the window"));
        hit(centerX - 19, y + ICON_MODULES - 19, 38, 38, "modules", () -> back = true);

        float avatarIn = Animation.easeOutBack(Animation.stagger(appear, 0.3f, 0.6f));
        float radius = 16 * avatarIn;
        if (radius > 0.1f) {
            r.texture(Profile.get().avatar(), centerX - radius, y + AVATAR_Y - radius, radius * 2, radius * 2, radius, Color.WHITE);
            r.circleOutline(centerX, y + AVATAR_Y, radius, 1, 0x1FFFFFFF);
        }
    }

    private void renderMain(GuiContext context, Renderer2D r, Theme theme, float appear, List<Entry> entries) {
        float mainX = x + SIDEBAR;
        r.rect(mainX - 1, y, MAIN + 1, HEIGHT, 0, RADIUS, RADIUS, 0, Color.BLACK);
        r.pushClip(mainX, y, MAIN, HEIGHT, 0, RADIUS, RADIUS, 0);
        BotSession controlled = BotManager.get().controlled();
        float glow = animate(context, "glow", controlled != null && !controlled.isPrimary());
        if (glow > 0.01f) {
            float pulse = 0.75f + 0.25f * (float) Math.sin(context.time * 2.4f);
            r.verticalGradient(mainX - RADIUS, y, MAIN + RADIUS, 160, RADIUS, Color.multiplyAlpha(theme.accent, 0.10f * glow * pulse), 0x00000000);
        }
        renderHeader(context, r, theme, appear, entries);
        int direction = Integer.compare(tab, lastTab);
        for (int i = 0; i < pages.length; i++) {
            float shown = context.animate(pages[i], i == tab ? 1 : 0, 0.9f);
            if (shown <= 0.01f) continue;
            float ease = Animation.easeOutCubic(shown);
            float slide = (1 - ease) * 26 * (i == tab ? direction : -direction);
            float pageAppear = i == tab ? Math.min(appear, 0.3f + 0.7f * shown) : appear;
            boolean allowed = context.hoverAllowed;
            int hitsBefore = hits.size();
            int rightBefore = rightHits.size();
            if (i != tab) context.hoverAllowed = false;
            r.pushAlpha(ease);
            r.push();
            r.translate(0, slide);
            if (i == BOTS) {
                renderList(context, r, theme, pageAppear, entries);
                renderDetails(context, r, theme, pageAppear);
            } else {
                renderInventoryPage(context, r, theme, pageAppear);
            }
            r.pop();
            r.popAlpha();
            context.hoverAllowed = allowed;
            if (i != tab) {
                hits.subList(hitsBefore, hits.size()).clear();
                rightHits.subList(rightBefore, rightHits.size()).clear();
            }
        }
        r.popClip();
    }

    private void renderHeader(GuiContext context, Renderer2D r, Theme theme, float appear, List<Entry> entries) {
        float headerIn = Animation.easeOutCubic(Animation.stagger(appear, 0.15f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);
        float textX = x + SIDEBAR + PAD;
        String title = tr("Bots");
        r.text(Theme.BOLD, title, textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, y + 39.4f), Theme.TITLE_SIZE, Theme.TEXT);

        int online = 0;
        for (Entry entry : entries) if (entry.session != null && entry.session.player() != null) online++;
        String count = online + " / " + entries.size();
        float badgeX = textX + Theme.BOLD.width(title, Theme.TITLE_SIZE) + 10;
        float badgeW = Theme.MEDIUM.width(count, 9.5f) + 24;
        r.rect(badgeX, y + 25, badgeW, 18, 9, Theme.FIELD);
        r.text(Theme.MEDIUM, count, badgeX + 12, Theme.textY(Theme.MEDIUM, 9.5f, y + 34), 9.5f, Theme.LABEL);

        ServerData server = BotManager.get().resolveServerData();
        String note = BotLog.last();
        String sub = server == null ? tr("Bots start after you join a server") : note.isEmpty() ? tr("Extra accounts on the same server") : note;
        float subWidth = MAIN - PAD * 2 - 150 - 16;
        subtitle.draw(r, Theme.REGULAR, Theme.REGULAR.trim(sub, Theme.SUBTITLE_SIZE, subWidth), textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, y + 55.5f),
            Theme.SUBTITLE_SIZE, Theme.MUTED, 0, context.delta);

        float pillX = x + SIDEBAR + MAIN - PAD - 150;
        float pillY = y + 25;
        boolean over = hovered(context, pillX, pillY, 150, 32);
        float hover = animate(context, "add", over);
        float press = pressed(context, "add");
        float pcx = pillX + 75;
        float pcy = pillY + 16;
        float scale = 1 - press * 0.04f;
        r.push();
        r.translate(pcx, pcy);
        r.scale(scale, scale);
        r.translate(-pcx, -pcy);
        r.rect(pillX, pillY, 150, 32, 16, Color.lerp(Theme.FIELD, Color.multiplyAlpha(theme.accent, 0.22f), hover));
        r.push();
        r.rotate(90 * hover, pillX + 20, pcy);
        Icons.plus(r, pillX + 20, pcy, 9, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        r.pop();
        r.text(Theme.REGULAR, tr("Add bot"), pillX + 34, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, pcy), Theme.LABEL_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        r.pop();
        hit(pillX, pillY, 150, 32, "add", () -> openDialog(null));
        r.pop();
        r.popAlpha();
    }

    private void renderList(GuiContext context, Renderer2D r, Theme theme, float appear, List<Entry> entries) {
        float left = x + SIDEBAR + PAD;
        float top = y + TOP;
        float bottom = y + HEIGHT - PAD;
        if (entries.isEmpty()) {
            emptyState(r, appear, left + LIST_WIDTH / 2, top + (bottom - top) / 2 - 20, IconFont.FILL_PLAYER, tr("No accounts"), tr("Press Add bot at the top"));
            return;
        }
        float overflow = Math.max(0, entries.size() * ROW_HEIGHT - (bottom - top));
        listScrollTarget = Math.clamp(listScrollTarget, 0, overflow);
        float offset = context.animate(listScroll, listScrollTarget, 1.5f);
        boolean inside = context.mouseY >= top && context.mouseY < bottom;
        r.pushClip(left - 6, top, LIST_WIDTH + 12, bottom - top);
        for (int i = 0; i < entries.size(); i++) {
            float rowY = top + i * ROW_HEIGHT - offset;
            if (rowY + ROW_HEIGHT < top || rowY > bottom) continue;
            float rowIn = Animation.easeOutCubic(Animation.stagger(appear, 0.2f + Math.min(i, 10) * 0.035f, 0.4f));
            r.pushAlpha(rowIn);
            r.push();
            r.translate((1 - rowIn) * 12, 0);
            listRow(context, r, theme, entries.get(i), left, rowY, inside);
            r.pop();
            r.popAlpha();
        }
        r.popClip();
        if (overflow > 0) {
            float travel = bottom - top;
            float thumb = Math.max(24, travel * travel / (travel + overflow));
            r.rect(left + LIST_WIDTH + 4, top + (travel - thumb) * (offset / overflow), 2, thumb, 1, 0x33FFFFFF);
        }
    }

    private void listRow(GuiContext context, Renderer2D r, Theme theme, Entry entry, float left, float rowY, boolean inside) {
        String name = entry.name;
        BotSession session = entry.session;
        float h = ROW_HEIGHT - 4;
        float cy = rowY + h / 2;
        boolean over = inside && hovered(context, left, rowY, LIST_WIDTH, h);
        boolean menuOpen = rowMenu != null && rowMenu.name.equals(name);
        boolean isSelected = session != null ? session == selected : name.equals(selectedIdle);
        float hover = animate(context, "row:" + name, over || menuOpen);
        float selection = animate(context, "selected:" + name, isSelected);
        r.rect(left, rowY, LIST_WIDTH, h, 9, Color.lerp(ROW, ROW_HOVER, hover));
        if (selection > 0.01f) {
            r.rect(left, rowY, LIST_WIDTH, h, 9, Color.multiplyAlpha(theme.accent, 0.18f * selection));
        }

        float head = HEAD_SIZE * (1 + hover * 0.06f);
        float headX = left + 22 - head / 2;
        float headY = cy - head / 2;
        Identifier skin = BotHeads.texture(name);
        int headTint = session == null ? 0xA6FFFFFF : Color.WHITE;
        r.texture(skin, headX, headY, head, head, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, 6, headTint, false);
        r.texture(skin, headX, headY, head, head, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, 6, headTint, false);

        float textX = left + 44;
        float textWidth = LIST_WIDTH - 44 - 34;
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(name, Theme.LABEL_SIZE, textWidth), textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, cy - 6), Theme.LABEL_SIZE,
            Color.lerp(session == null ? Theme.LABEL : Theme.TEXT_80, Theme.TEXT, Math.max(hover, selection)));
        r.text(Theme.REGULAR, Theme.REGULAR.trim(capitalize(status(session)), 9.5f, textWidth), textX, Theme.textY(Theme.REGULAR, 9.5f, cy + 7), 9.5f,
            session != null && session.isControlled() ? theme.accent : Theme.MUTED);

        if (!inside) return;
        hit(left, rowY, LIST_WIDTH, h, "row:" + name, () -> clickRow(entry));
        rightHits.add(new Hit(left, rowY, LIST_WIDTH, h, "menu:" + name, () -> openRowMenu(name, context.mouseX, context.mouseY)));

        boolean primary = session != null && session.isPrimary();
        if (primary) return;
        float actionIn = Animation.easeOutBack(animate(context, "quick:" + name, over));
        if (actionIn < 0.01f) return;
        float bx = left + LIST_WIDTH - 30;
        float by = cy - 12;
        boolean overAction = hovered(context, bx, by, 24, 24);
        float actionHover = animate(context, "quickhover:" + name, overAction);
        int tint = session == null ? GREEN : RED;
        r.circle(bx + 12, cy, 12 * actionIn, Color.lerp(0xFF1C1C20, Color.multiplyAlpha(tint, 0.3f), actionHover));
        int iconColor = Color.lerp(Theme.LABEL, Theme.TEXT, actionHover);
        if (session == null) r.icon(IconFont.PLAY, bx + 12.6f, cy, 8 * actionIn, iconColor);
        else Icons.cross(r, bx + 12, cy, 7 * actionIn, iconColor);
        if (overAction) context.tooltip(name, tr(session == null ? "Connect" : "Disconnect"));
        hit(bx, by, 24, 24, "quick:" + name, () -> {
            if (session == null) start(name);
            else stop(session);
        });
    }

    private void clickRow(Entry entry) {
        long now = System.currentTimeMillis();
        BotSession session = entry.session;
        boolean same = session != null ? session == selected : entry.name.equals(selectedIdle);
        boolean doubleClick = same && now - lastClickAt <= DOUBLE_CLICK_MS;
        lastClickAt = doubleClick ? 0 : now;
        if (session != null) {
            selected = session;
            selectedIdle = null;
            if (doubleClick && session != BotManager.get().controlled()) BotControl.switchTo(session);
            return;
        }
        selectedIdle = entry.name;
        selected = null;
        if (doubleClick) start(entry.name);
    }

    private static int statusColor(Theme theme, @Nullable BotSession session) {
        if (session == null) return 0x40FFFFFF;
        if (session.isControlled()) return theme.accent;
        return session.player() != null ? GREEN : YELLOW;
    }

    private static String status(@Nullable BotSession session) {
        if (session == null) return tr("not running");
        if (session.isControlled()) return tr("you are playing");
        if (session.player() == null) return tr("connecting");
        return dimension(session);
    }

    private static String dimension(BotSession session) {
        LocalPlayer player = session.player();
        if (player == null) return tr("not in game");
        String path = player.level().dimension().identifier().getPath();
        return switch (path) {
            case "the_nether" -> tr("nether");
            case "the_end" -> tr("the end");
            case "overworld" -> session.isControlled() ? tr("on screen") : tr("in background");
            default -> path;
        };
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }

    private void emptyState(Renderer2D r, float appear, float cx, float cy, Icon icon, String title, String text) {
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.5f));
        r.pushAlpha(in);
        float shift = (1 - in) * 8;
        r.icon(icon, cx, cy - 22 + shift, 26, Theme.MUTED);
        r.centeredText(Theme.BOLD, title, cx, Theme.textY(Theme.BOLD, 13, cy + 10 + shift), 13, Theme.TEXT);
        r.centeredText(Theme.REGULAR, text, cx, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy + 28 + shift), Theme.LABEL_SIZE, Theme.MUTED);
        r.popAlpha();
    }

    private void renderDetails(GuiContext context, Renderer2D r, Theme theme, float appear) {
        float cardX = x + SIDEBAR + PAD + LIST_WIDTH + GAP;
        float cardY = y + TOP;
        float cardW = MAIN - PAD * 2 - LIST_WIDTH - GAP;
        float cardH = HEIGHT - TOP - PAD;
        float in = Animation.easeOutCubic(Animation.stagger(appear, 0.25f, 0.5f));
        if (in <= 0.01f) return;
        r.pushAlpha(in);
        r.push();
        r.translate((1 - in) * 16, 0);
        r.rect(cardX, cardY, cardW, cardH, 12, Theme.CARD);
        if (selected != null) renderSession(context, r, theme, appear, selected, cardX + 14, cardY, cardW - 28);
        else if (selectedIdle != null) renderIdle(context, r, theme, selectedIdle, cardX + 14, cardY, cardW - 28);
        else {
            String text = BotManager.get().resolveServerData() == null ? tr("Bots start after you join a server") : tr("Pick an account on the left");
            emptyState(r, appear, cardX + cardW / 2, cardY + cardH / 2 - 14, IconFont.FILL_PLAYER, tr("Bots"), text);
        }
        r.pop();
        r.popAlpha();
    }

    private void cardTitle(Renderer2D r, Theme theme, float left, float top, float w, String name, String status, int statusColor) {
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(name, Theme.NAME_SIZE, w * 0.6f), left, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, top + 20), Theme.NAME_SIZE, Theme.TEXT);
        String shown = capitalize(status);
        float width = Theme.MEDIUM.width(shown, 9.5f);
        r.text(Theme.MEDIUM, shown, left + w - width, Theme.textY(Theme.MEDIUM, 9.5f, top + 20), 9.5f, statusColor);
    }

    private void renderSession(GuiContext context, Renderer2D r, Theme theme, float appear, BotSession session, float left, float top, float w) {
        LocalPlayer player = session.player();
        cardTitle(r, theme, left, top, w, session.nickname(), status(session), statusColor(theme, session));
        String stage = anyWorkOn(session.nickname()) ? tr("working") : tr("off");
        String stats = tr("anarchy") + " " + BotStats.anarchyText(session) + "  ·  " + tr("balance") + " " + BotStats.balanceText(session) + "  ·  " + tr("stage") + " " + stage;
        renderHealth(context, r, left, top + 40, w, player, Theme.REGULAR.trim(stats, Theme.HINT_SIZE, w * 0.62f));

        renderActions(context, r, theme, session, left, top + 54, w);
        float boxY = top + 54 + BUTTON_HEIGHT + 10;
        renderBox(context, r, theme, session, player, left, boxY, w);
        float modulesY = boxY + BOX_HEIGHT + 18;
        r.text(Theme.MEDIUM, tr("Bot modules"), left, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, modulesY), Theme.LABEL_SIZE, Theme.LABEL);
        String hint = tr("Right click: settings");
        r.text(Theme.REGULAR, hint, left + w - Theme.REGULAR.width(hint, Theme.HINT_SIZE), Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, modulesY), Theme.HINT_SIZE, Theme.MUTED);
        float gridBottom = renderModules(context, r, theme, appear, session, left, modulesY + 12, w);

        BotAccount account = BotAccountStore.find(session.nickname());
        if (account != null) {
            switchRow(context, r, theme, "autojoin", left, gridBottom + 10, w, tr("Join together with me"), account.autoJoin,
                () -> BotAccountStore.update(session.nickname(), a -> a.autoJoin = !a.autoJoin));
        }
    }

    private void renderIdle(GuiContext context, Renderer2D r, Theme theme, String name, float left, float top, float w) {
        BotAccount account = BotAccountStore.find(name);
        if (account == null) return;
        cardTitle(r, theme, left, top, w, name, tr("not running"), 0x66FFFFFF);
        String proxy = tr("Proxy") + ": " + proxyName(account.proxy == null ? "" : account.proxy);
        r.text(Theme.REGULAR, proxy, left, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, top + 40), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        float buttonW = (w - 16) / 3;
        float by = top + 56;
        button(context, r, "idle.start", left, by, buttonW, BUTTON_HEIGHT, IconFont.PLAY, tr("Connect"), theme.accent, true, () -> start(name));
        button(context, r, "idle.edit", left + buttonW + 8, by, buttonW, BUTTON_HEIGHT, null, tr("edit"), 0, true, () -> openDialog(name));
        boolean confirm = name.equals(pendingDelete) && System.currentTimeMillis() - pendingAt < CONFIRM_MS;
        button(context, r, "idle.delete", left + (buttonW + 8) * 2, by, buttonW, BUTTON_HEIGHT, null, confirm ? tr("sure?") : tr("delete"), RED, true, () -> confirmDelete(name));
        switchRow(context, r, theme, "autojoin.idle", left, by + BUTTON_HEIGHT + 12, w, tr("Join together with me"), account.autoJoin,
            () -> BotAccountStore.update(name, a -> a.autoJoin = !a.autoJoin));
        r.text(Theme.REGULAR, tr("The bot connects by itself when you join a server"), left, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, by + BUTTON_HEIGHT + 12 + MODULE_HEIGHT + 12),
            Theme.HINT_SIZE, Theme.MUTED);
    }

    private void renderHealth(GuiContext context, Renderer2D r, float left, float top, float w, @Nullable LocalPlayer player, String stats) {
        float statsW = Theme.REGULAR.width(stats, Theme.HINT_SIZE);
        r.text(Theme.REGULAR, stats, left + w - statsW, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, top), Theme.HINT_SIZE, Theme.MUTED);
        w -= statsW + 12;
        float hp = player == null ? 0 : player.getHealth();
        float max = player == null ? 20 : Math.max(1, player.getMaxHealth());
        float ratio = context.animate(health, Math.clamp(hp / max, 0, 1), 1.2f);
        String text = player == null ? "—" : Math.round(hp) + " / " + Math.round(max);
        r.icon(IconFont.FILL_HEART, left + 5, top, 9, Color.lerp(0x66FF4D5E, RED, ratio));
        r.text(Theme.MEDIUM, text, left + 14, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, top), Theme.DESCRIPTION_SIZE, Theme.LABEL);
        float barX = left + 14 + Theme.MEDIUM.width(text, Theme.DESCRIPTION_SIZE) + 10;
        float barW = left + w - barX;
        r.rect(barX, top - 2, barW, 4, 2, 0xFF1E1E22);
        if (ratio > 0.01f) r.rect(barX, top - 2, Math.max(4, barW * ratio), 4, 2, Color.WHITE);
    }

    /** Chat or preview of the bot; switched like the panel pages: sliding blob behind the icons, pages cross-fade and slide. */
    private void renderBox(GuiContext context, Renderer2D r, Theme theme, BotSession session, @Nullable LocalPlayer player, float left, float top, float w) {
        r.rect(left, top, w, BOX_HEIGHT, 9, ROW);
        r.pushClip(left, top, w, BOX_HEIGHT, 9);
        int direction = Integer.compare(boxMode, lastBoxMode);
        for (int i = 0; i < boxPages.length; i++) {
            float shown = context.animate(boxPages[i], i == boxMode ? 1 : 0, 0.9f);
            if (shown <= 0.01f) continue;
            float ease = Animation.easeOutCubic(shown);
            float slide = (1 - ease) * 14 * (i == boxMode ? direction : -direction);
            boolean allowed = context.hoverAllowed;
            int hitsBefore = hits.size();
            if (i != boxMode) context.hoverAllowed = false;
            r.pushAlpha(ease);
            r.push();
            r.translate(0, slide);
            if (i == BOX_CHAT) renderChat(context, r, theme, session, left, top, w);
            else renderPreview(context, r, session, player, left, top, w);
            r.pop();
            r.popAlpha();
            context.hoverAllowed = allowed;
            if (i != boxMode) hits.subList(hitsBefore, hits.size()).clear();
        }
        r.popClip();

        float tabsX = left + w - 6 - BOX_TAB * 2;
        float tabsY = top + 6;
        r.rect(tabsX - 2, tabsY - 2, BOX_TAB * 2 + 4, BOX_TAB + 4, 8, 0xB3000000);
        float blobX = context.spring(boxBlob, boxMode * BOX_TAB, 260, 22);
        float stretch = Math.min(Math.abs(boxBlob.velocity()) * 0.02f, 6);
        r.rect(tabsX + blobX - stretch / 2, tabsY, BOX_TAB + stretch, BOX_TAB, 6, 0x14FFFFFF);
        for (int i = 0; i < 2; i++) {
            int index = i;
            float ix = tabsX + i * BOX_TAB;
            boolean over = hovered(context, ix, tabsY, BOX_TAB, BOX_TAB);
            float hover = animate(context, "boxtab:" + i, over);
            float press = pressed(context, "boxtab:" + i);
            float selection = Animation.clamp01(1 - Math.abs(blobX - i * BOX_TAB) / BOX_TAB);
            float size = 8.5f * (1 + hover * 0.1f - press * 0.08f);
            int color = Theme.icon(Color.withAlpha(Color.WHITE, 0.42f + 0.58f * Math.max(selection, hover * 0.8f)));
            r.icon(i == BOX_CHAT ? IconFont.KEYBOARD : IconFont.LUM_CAST, ix + BOX_TAB / 2, tabsY + BOX_TAB / 2, size, color);
            if (over) context.tooltip(tr(i == BOX_CHAT ? "Chat" : "Preview"), tr(i == BOX_CHAT ? "The bot's own chat, type to write as the bot" : "What the bot sees"));
            hit(ix, tabsY, BOX_TAB, BOX_TAB, "boxtab:" + i, () -> selectBox(index));
        }
    }

    private void selectBox(int next) {
        if (next == boxMode) return;
        lastBoxMode = boxMode;
        boxMode = next;
        if (next != BOX_CHAT) chatInput.focused = false;
    }

    private void renderChat(GuiContext context, Renderer2D r, Theme theme, BotSession session, float left, float top, float w) {
        float areaX = left + 10;
        float areaY = top + 6;
        float areaW = w - 20 - BOX_TAB * 2 - 4;
        float areaH = BOX_HEIGHT - 6 - INPUT_HEIGHT - 12;
        chatArea[0] = left;
        chatArea[1] = top;
        chatArea[2] = w;
        chatArea[3] = areaH + 6;
        List<List<BotChatBox.Segment>> lines = chatBox.lines(BotChatBox.chatOf(session), Theme.REGULAR, CHAT_SIZE, areaW);
        float total = lines.size() * CHAT_LINE;
        chatMax = Math.max(0, total - areaH);
        chatScrollTarget = Math.clamp(chatScrollTarget, 0, chatMax);
        float offset = context.animate(chatScroll, chatScrollTarget, 1.5f);
        r.pushClip(left, areaY, w, areaH);
        if (lines.isEmpty()) {
            r.text(Theme.REGULAR, tr("No messages yet"), areaX, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, areaY + areaH / 2), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }
        float lineY = areaY + areaH - CHAT_LINE / 2 + offset;
        for (int i = lines.size() - 1; i >= 0 && lineY > areaY - CHAT_LINE; i--) {
            if (lineY < areaY + areaH + CHAT_LINE) {
                float tx = areaX;
                for (BotChatBox.Segment segment : lines.get(i)) {
                    r.text(Theme.REGULAR, segment.text(), tx, Theme.textY(Theme.REGULAR, CHAT_SIZE, lineY), CHAT_SIZE, segment.color());
                    tx += Theme.REGULAR.width(segment.text(), CHAT_SIZE);
                }
            }
            lineY -= CHAT_LINE;
        }
        r.popClip();
        if (chatMax > 0) {
            float thumb = Math.max(14, areaH * areaH / (areaH + chatMax));
            r.rect(left + w - 5, areaY + (areaH - thumb) * (1 - offset / chatMax), 2, thumb, 1, 0x33FFFFFF);
        }

        float fieldX = left + 6;
        float fieldY = top + BOX_HEIGHT - 6 - INPUT_HEIGHT;
        float fieldW = w - 12;
        boolean over = hovered(context, fieldX, fieldY, fieldW, INPUT_HEIGHT);
        float hover = animate(context, "chat.field", over);
        float focus = animate(context, "chat.focus", chatInput.focused);
        r.rect(fieldX, fieldY, fieldW, INPUT_HEIGHT, 7, Color.lerp(Theme.FIELD, 0x14FFFFFF, Math.max(hover * 0.6f, focus)));
        float cy = fieldY + INPUT_HEIGHT / 2;
        float textX = fieldX + 9;
        float available = fieldW - 18;
        r.pushClip(fieldX + 3, fieldY, fieldW - 6, INPUT_HEIGHT);
        if (chatInput.text.isEmpty()) {
            r.text(Theme.REGULAR, Lang.format("Write as %s", session.nickname()), textX, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cy), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        } else {
            String shown = chatInput.text;
            while (shown.length() > 1 && Theme.MEDIUM.width(shown, Theme.DESCRIPTION_SIZE) > available) shown = shown.substring(shown.offsetByCodePoints(0, 1));
            r.text(Theme.MEDIUM, shown, textX, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, cy), Theme.DESCRIPTION_SIZE, Theme.TEXT);
            textX += Theme.MEDIUM.width(shown, Theme.DESCRIPTION_SIZE) + 1;
        }
        if (chatInput.focused) {
            float blink = (float) (0.5 + 0.5 * Math.cos(context.time * 7));
            r.rect(textX, cy - 5, 1, 10, 0.5f, Color.multiplyAlpha(theme.accent, blink));
        }
        r.popClip();
        hit(fieldX, fieldY, fieldW, INPUT_HEIGHT, "chat.field", () -> chatInput.focused = true);
    }

    private void renderPreview(GuiContext context, Renderer2D r, BotSession session, @Nullable LocalPlayer player, float left, float top, float w) {
        Identifier texture = player != null ? view.texture(session) : null;
        if (texture != null) {
            float aspect = (float) BotViewRenderer.WIDTH / BotViewRenderer.HEIGHT;
            float box = w / BOX_HEIGHT;
            // crop to fill without stretching: wider box crops top/bottom, taller box crops the sides
            float v0 = box > aspect ? (1 - aspect / box) / 2 : 0;
            float u0 = box < aspect ? (1 - box / aspect) / 2 : 0;
            r.texture(texture, left, top, w, BOX_HEIGHT, u0, v0, 1 - u0, 1 - v0, 9, Color.WHITE, false);
            String position = player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ();
            r.text(Theme.MEDIUM, position, left + 10, Theme.textY(Theme.MEDIUM, 9, top + BOX_HEIGHT - 10), 9, Color.withAlpha(Color.WHITE, 0.8f));
        } else {
            float pulse = 1 + 0.06f * (float) Math.sin(context.time * 3);
            r.icon(IconFont.FILL_GLOBE, left + w / 2, top + BOX_HEIGHT / 2, 18 * pulse, Theme.MUTED);
        }
    }

    private void sendChat() {
        String text = chatInput.text.trim();
        BotSession session = selected;
        if (text.isEmpty() || session == null) return;
        BotManager.get().say(session, text);
        chatInput.text = "";
        chatScrollTarget = 0;
    }

    private void renderActions(GuiContext context, Renderer2D r, Theme theme, BotSession session, float left, float top, float w) {
        float bw = (w - 16) / 3;
        boolean controlled = session == BotManager.get().controlled();
        boolean ready = session.isInGame();
        boolean canSwitch = !controlled && ready;
        String play = controlled ? tr("on screen") : ready ? tr("play") : tr("connecting");
        button(context, r, "play", left, top, bw, BUTTON_HEIGHT, canSwitch ? IconFont.PLAY : null, play, theme.accent, canSwitch, () -> BotControl.switchTo(session));
        float mx = left + bw + 8;
        String nickname = session.nickname();
        if (anyWorkOn(nickname)) {
            button(context, r, "hub", mx, top, bw, BUTTON_HEIGHT, null, tr("go to /hub"), YELLOW, true, () -> goToHub(session));
        } else {
            boolean available = !controlled && ready;
            button(context, r, "follow", mx, top, bw, BUTTON_HEIGHT, null, session.follow ? tr("stop") : tr("follow me"), session.follow ? GREEN : 0,
                available || session.follow, () -> session.setFollow(!session.follow));
        }
        boolean stoppable = !session.isPrimary();
        button(context, r, "disconnect", left + (bw + 8) * 2, top, bw, BUTTON_HEIGHT, null, tr("disconnect"), RED, stoppable, () -> stop(session));
    }

    private static void goToHub(BotSession session) {
        String nickname = session.nickname();
        for (String name : BotModules.WHITELIST) if (BotModules.on(nickname, name)) BotModules.toggle(nickname, name);
        session.setFollow(false);
        BotManager.get().say(session, "/hub");
        BotLog.say(Lang.format("%s: functions off, going to the hub", nickname));
    }

    private float renderModules(GuiContext context, Renderer2D r, Theme theme, float appear, BotSession session, float left, float top, float w) {
        List<Module> modules = botModules();
        if (modules.isEmpty()) {
            r.text(Theme.REGULAR, tr("No bot modules available"), left, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, top + 12), Theme.DESCRIPTION_SIZE, Theme.MUTED);
            return top + 24;
        }
        String nickname = session.nickname();
        float tileW = (w - 8) / 2;
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            float tx = left + (i % 2) * (tileW + 8);
            float ty = top + (i / 2) * (MODULE_HEIGHT + 8);
            float tileIn = Animation.easeOutBack(Animation.stagger(appear, 0.35f + i * 0.05f, 0.4f));
            r.push();
            r.translate(tx + tileW / 2, ty + MODULE_HEIGHT / 2);
            r.scale(0.9f + 0.1f * tileIn, 0.9f + 0.1f * tileIn);
            r.translate(-(tx + tileW / 2), -(ty + MODULE_HEIGHT / 2));
            switchRow(context, r, theme, "module:" + module.name, tx, ty, tileW, Lang.tr(module.name), BotModules.on(nickname, module.name), () -> {
                boolean now = BotModules.toggle(nickname, module.name);
                BotLog.note(Lang.tr(module.name) + " · " + nickname + ": " + tr(now ? "on" : "off"));
            });
            r.pop();
            rightHits.add(new Hit(tx, ty, tileW, MODULE_HEIGHT, "settings:" + module.name, () -> openSettings(module, session, tx, ty + MODULE_HEIGHT + 4)));
        }
        return top + (modules.size() + 1) / 2 * (MODULE_HEIGHT + 8) - 8;
    }

    private static List<Module> botModules() {
        List<Module> modules = new ArrayList<>();
        for (String name : BotModules.WHITELIST) {
            Module module = BotModules.module(name);
            if (module != null) modules.add(module);
        }
        return modules;
    }

    private static boolean anyWorkOn(String nickname) {
        for (String name : BotModules.WORK) if (BotModules.module(name) != null && BotModules.on(nickname, name)) return true;
        return false;
    }

    private void switchRow(GuiContext context, Renderer2D r, Theme theme, String key, float sx, float sy, float w, String label, boolean on, Runnable toggle) {
        boolean over = hovered(context, sx, sy, w, MODULE_HEIGHT);
        float hover = animate(context, "hover:" + key, over);
        float state = animate(context, "on:" + key, on);
        float press = pressed(context, key);
        r.rect(sx, sy, w, MODULE_HEIGHT, 9, Color.lerp(Color.lerp(ROW, ROW_HOVER, hover), Color.multiplyAlpha(theme.accent, 0.16f), state * 0.6f));
        r.text(Theme.REGULAR, Theme.REGULAR.trim(label, Theme.LABEL_SIZE, w - 56), sx + 12, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, sy + MODULE_HEIGHT / 2), Theme.LABEL_SIZE,
            Color.lerp(Theme.LABEL, Theme.TEXT, Math.max(state, hover * 0.5f)));
        float trackX = sx + w - 12 - 26;
        float trackY = sy + MODULE_HEIGHT / 2 - 7;
        r.rect(trackX, trackY, 26, 14, 7, Color.lerp(Theme.SWITCH_OFF, theme.accent, state));
        float knob = 5 * (1 + press * 0.15f);
        float knobX = trackX + 7 + 12 * Animation.easeOutBack(state);
        r.circle(knobX, trackY + 7, knob, Color.lerp(Theme.KNOB_OFF, Color.WHITE, state));
        hit(sx, sy, w, MODULE_HEIGHT, key, toggle);
    }

    private void button(GuiContext context, Renderer2D r, String key, float bx, float by, float w, float h, @Nullable Icon icon, String label, int tint, boolean enabled,
                        Runnable action) {
        boolean over = enabled && hovered(context, bx, by, w, h);
        float hover = animate(context, "hover:" + key, over);
        float press = pressed(context, key);
        float scale = 1 - press * 0.04f;
        float cx = bx + w / 2;
        float cy = by + h / 2;
        r.push();
        r.translate(cx, cy);
        r.scale(scale, scale);
        r.translate(-cx, -cy);
        r.pushAlpha(enabled ? 1 : 0.45f);
        if (tint == 0) {
            r.rect(bx, by, w, h, 9, Color.lerp(Theme.FIELD, 0x17FFFFFF, hover));
        } else {
            r.rect(bx, by, w, h, 9, Color.multiplyAlpha(tint, 0.16f + 0.12f * hover));
        }
        int text = Color.lerp(tint == 0 ? Theme.LABEL : Theme.TEXT_80, Theme.TEXT, hover);
        String shown = Theme.MEDIUM.trim(capitalize(label), Theme.DESCRIPTION_SIZE + 0.5f, w - (icon == null ? 12 : 28));
        float textW = Theme.MEDIUM.width(shown, Theme.DESCRIPTION_SIZE + 0.5f);
        float startX = cx - (textW + (icon == null ? 0 : 14)) / 2;
        if (icon != null) r.icon(icon, startX + 4, cy, 8, text);
        r.text(Theme.MEDIUM, shown, startX + (icon == null ? 0 : 14), Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE + 0.5f, cy), Theme.DESCRIPTION_SIZE + 0.5f, text);
        r.popAlpha();
        r.pop();
        if (enabled) hit(bx, by, w, h, key, action);
    }

    private void renderInventoryPage(GuiContext context, Renderer2D r, Theme theme, float appear) {
        BotSession session = selected;
        float left = x + SIDEBAR + PAD;
        float top = y + TOP;
        invSlots.clear();
        invSession = null;
        if (session == null) {
            emptyState(r, appear, x + SIDEBAR + MAIN / 2, top + (HEIGHT - TOP - PAD) / 2 - 20, IconFont.FILL_SHIRT, tr("Inventory"), tr("Pick a running bot on the first page"));
            return;
        }
        LocalPlayer player = session.player();
        float inventoryIn = Animation.easeOutCubic(Animation.stagger(appear, 0.2f, 0.5f));
        r.pushAlpha(inventoryIn);
        r.push();
        r.translate(0, (1 - inventoryIn) * 10);
        renderInventory(context, r, theme, session, player, left, top, MAIN - PAD * 2, HEIGHT - TOP - PAD);
        r.pop();
        r.popAlpha();
    }

    private void renderInventory(GuiContext context, Renderer2D r, Theme theme, BotSession session, @Nullable LocalPlayer player, float left, float top, float w, float h) {
        r.rect(left, top, w, h, 12, Theme.CARD);
        r.text(Theme.MEDIUM, tr("Inventory"), left + 14, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, top + 20), Theme.NAME_SIZE, Theme.TEXT);
        r.text(Theme.REGULAR, Lang.format("%s · drag items, shift-click to move, middle click for actions", session.nickname()), left + 14,
            Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, top + 33), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        Inventory inventory = player == null ? null : player.getInventory();
        invSession = player == null ? null : session;
        invCard[0] = left;
        invCard[1] = top;
        invCard[2] = w;
        invCard[3] = h;
        float s = INV_SLOT;
        float g = INV_GAP;
        float gridW = 9 * s + 8 * g;
        float gridH = 5 * s + 2 * g + 2 * INV_SECTION;
        float slotX = left + (w - gridW) / 2;
        float row = top + 44 + (h - 44 - gridH) / 2;
        for (int i = 0; i < 4; i++) slot(context, r, session, inventory, 39 - i, slotX + i * (s + g), row);
        slot(context, r, session, inventory, 40, slotX + 8 * (s + g), row);
        float main = row + s + INV_SECTION;
        for (int line = 0; line < 3; line++) {
            for (int col = 0; col < 9; col++) slot(context, r, session, inventory, 9 + line * 9 + col, slotX + col * (s + g), main + line * (s + g));
        }
        float hotbar = main + 3 * s + 2 * g + INV_SECTION;
        hotbarSession = session;
        hotbarX = slotX;
        hotbarY = hotbar;
        if (inventory != null) {
            float selection = context.animate(hotbarSelection, inventory.getSelectedSlot(), 1.8f);
            float sx = slotX + selection * (s + g);
            r.rect(sx - 2, hotbar - 2, s + 4, s + 4, 10, Color.multiplyAlpha(theme.accent, 0.42f));
        }
        for (int col = 0; col < 9; col++) slot(context, r, session, inventory, col, slotX + col * (s + g), hotbar);
    }

    private void slot(GuiContext context, Renderer2D r, BotSession session, @Nullable Inventory inventory, int index, float sx, float sy) {
        float s = INV_SLOT;
        ItemStack stack = inventory == null ? ItemStack.EMPTY : inventory.getItem(index);
        if (inventory != null) invSlots.add(new InvSlot(index, sx, sy));
        boolean menuHere = slotMenu != null && slotMenu.index == index;
        boolean over = hovered(context, sx, sy, s, s);
        float hover = animate(context, "slot:" + index, over || menuHere);
        float press = pressed(context, "slot:" + index);
        r.rect(sx, sy, s, s, 8, Color.lerp(ROW, ROW_HOVER, hover));
        if (stack.isEmpty()) return;
        float lift = hover * 2 + press * -1.5f;
        float inset = s * 0.16f - hover * 1.2f;
        itemIcon(r, stack, sx + inset, sy + inset - lift, s - inset * 2, session.level());
        stackDecorations(r, stack, sx, sy, s);
        if (over && carried(session).isEmpty()) tooltipStack = stack;
    }

    private static void stackDecorations(Renderer2D r, ItemStack stack, float sx, float sy, float s) {
        if (stack.isDamaged()) {
            float fill = 1 - (float) stack.getDamageValue() / Math.max(1, stack.getMaxDamage());
            r.rect(sx + 6, sy + s - 6, s - 12, 2, 1, 0x59000000);
            r.rect(sx + 6, sy + s - 6, (s - 12) * fill, 2, 1, Color.lerp(RED, GREEN, fill));
        }
        if (stack.getCount() > 1) {
            String count = Integer.toString(stack.getCount());
            r.text(Theme.BOLD, count, sx + s - 5 - Theme.BOLD.width(count, 10), Theme.textY(Theme.BOLD, 10, sy + s - 9), 10, Theme.TEXT);
        }
    }

    private static ItemStack carried(@Nullable BotSession session) {
        LocalPlayer player = session == null ? null : session.player();
        return player == null ? ItemStack.EMPTY : player.inventoryMenu.getCarried();
    }

    private void renderCarried(GuiContext context, Renderer2D r) {
        BotSession session = invSession;
        if (session == null || tab != INVENTORY) return;
        ItemStack stack = carried(session);
        if (stack.isEmpty()) return;
        float s = INV_SLOT;
        float cx = context.mouseX - s / 2;
        float cy = context.mouseY - s / 2;
        itemIcon(r, stack, cx + s * 0.12f, cy + s * 0.12f, s * 0.76f, session.level());
        stackDecorations(r, stack, cx, cy, s);
    }

    private void renderStackTooltip(GuiContext context, Renderer2D r) {
        ItemStack stack = tooltipStack;
        tooltipStack = null;
        if (stack == null || stack.isEmpty() || popoverOpen()) return;
        String name = stack.getHoverName().getString();
        TextColor custom = stack.getHoverName().getStyle().getColor();
        TextColor rarity = TextColor.fromLegacyFormat(stack.getRarity().color());
        int nameColor = custom != null ? 0xFF000000 | custom.getValue() : rarity != null ? 0xFF000000 | rarity.getValue() : Theme.TEXT;
        List<String> lines = new ArrayList<>();
        for (var entry : stack.getEnchantments().entrySet()) lines.add(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
        if (stack.isDamageableItem()) lines.add(Lang.format("Durability %s / %s", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()));
        float w = Theme.MEDIUM.width(name, Theme.LABEL_SIZE) + 20;
        for (String line : lines) w = Math.max(w, Theme.REGULAR.width(line, Theme.DESCRIPTION_SIZE) + 20);
        float h = 24 + lines.size() * 13;
        float tx = Math.min(context.mouseX + 12, x + WIDTH - w - 6);
        float ty = Math.min(context.mouseY + 12, y + HEIGHT - h - 6);
        r.rect(tx, ty, w, h, 9, Theme.POPOVER);
        r.text(Theme.MEDIUM, name, tx + 10, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, ty + 13), Theme.LABEL_SIZE, nameColor);
        for (int i = 0; i < lines.size(); i++) {
            r.text(Theme.REGULAR, lines.get(i), tx + 10, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, ty + 26 + i * 13), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }
    }

    private @Nullable InvSlot slotAt(float mx, float my) {
        for (InvSlot slot : invSlots) {
            if (mx >= slot.x() && mx < slot.x() + INV_SLOT && my >= slot.y() && my < slot.y() + INV_SLOT) return slot;
        }
        return null;
    }

    private void click(BotSession session, int menuSlot, int button, ContainerInput input) {
        BotManager.get().runAs(session, () -> {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            MultiPlayerGameMode gameMode = mc.gameMode;
            if (player == null || gameMode == null) return;
            if (player.containerMenu != player.inventoryMenu) player.closeContainer();
            gameMode.handleContainerInput(player.inventoryMenu.containerId, menuSlot, button, input, player);
        });
    }

    private int inventoryClick(float mx, float my, int button) {
        BotSession session = invSession;
        if (session == null || !BotManager.get().sessions().contains(session)) return -1;
        InvSlot slot = slotAt(mx, my);
        boolean holding = !carried(session).isEmpty();
        if (slot == null) {
            if (!holding) return -1;
            boolean inCard = mx >= invCard[0] && mx < invCard[0] + invCard[2] && my >= invCard[1] && my < invCard[1] + invCard[3];
            if (!inCard && (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT)) {
                click(session, -999, button == InputConstants.MOUSE_BUTTON_LEFT ? 0 : 1, ContainerInput.PICKUP);
            }
            return HANDLED;
        }
        presses.computeIfAbsent("slot:" + slot.index(), k -> new Spring(0)).kick(6);
        int menuSlot = menuSlot(slot.index());
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
            LocalPlayer player = session.player();
            if (!holding && player != null && !player.getInventory().getItem(slot.index()).isEmpty()) {
                openSlotMenu(session, slot.index(), slot.x() + INV_SLOT / 2, slot.y() + INV_SLOT);
            }
            return HANDLED;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) return HANDLED;
        closePopovers();
        if (!holding && Minecraft.getInstance().hasShiftDown()) {
            click(session, menuSlot, 0, ContainerInput.QUICK_MOVE);
            return HANDLED;
        }
        click(session, menuSlot, button == InputConstants.MOUSE_BUTTON_LEFT ? 0 : 1, ContainerInput.PICKUP);
        dragFrom = !holding && button == InputConstants.MOUSE_BUTTON_LEFT && !carried(session).isEmpty() ? slot.index() : -1;
        return HANDLED;
    }

    private void inventoryRelease(float mx, float my, int button) {
        int from = dragFrom;
        dragFrom = -1;
        BotSession session = invSession;
        if (from < 0 || button != InputConstants.MOUSE_BUTTON_LEFT || session == null || carried(session).isEmpty()) return;
        InvSlot slot = slotAt(mx, my);
        if (slot != null && slot.index() != from) click(session, menuSlot(slot.index()), 0, ContainerInput.PICKUP);
    }

    private boolean inventoryKey(int key) {
        BotSession session = invSession;
        if (session == null || tab != INVENTORY || popoverOpen()) return false;
        InvSlot slot = slotAt(lastMouseX, lastMouseY);
        if (slot == null || !carried(session).isEmpty()) return false;
        if (key >= InputConstants.KEY_1 && key < InputConstants.KEY_1 + 9) {
            click(session, menuSlot(slot.index()), key - InputConstants.KEY_1, ContainerInput.SWAP);
            return true;
        }
        if (key == InputConstants.KEY_Q) {
            click(session, menuSlot(slot.index()), Minecraft.getInstance().hasControlDown() ? 1 : 0, ContainerInput.THROW);
            return true;
        }
        return false;
    }

    private void returnCarried() {
        dragFrom = -1;
        BotSession session = invSession;
        if (session == null || !BotManager.get().sessions().contains(session) || carried(session).isEmpty()) return;
        BotManager.get().runAs(session, () -> {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            MultiPlayerGameMode gameMode = mc.gameMode;
            if (player == null || gameMode == null) return;
            var menu = player.inventoryMenu;
            int id = menu.containerId;
            for (int slot = 9; slot <= 44 && !menu.getCarried().isEmpty(); slot++) {
                ItemStack there = menu.getSlot(slot).getItem();
                if (there.isEmpty() || ItemStack.isSameItemSameComponents(there, menu.getCarried()) && there.getCount() < there.getMaxStackSize()) {
                    gameMode.handleContainerInput(id, slot, 0, ContainerInput.PICKUP, player);
                }
            }
            if (!menu.getCarried().isEmpty()) player.closeContainer();
        });
    }

    private void itemIcon(Renderer2D r, ItemStack stack, float ix, float iy, float size, @Nullable ClientLevel level) {
        itemState.clear();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(itemState, stack, ItemDisplayContext.GUI, level, null, 0);
        var material = itemState.pickParticleMaterial(itemRandom);
        if (material != null) {
            var sprite = material.sprite();
            r.texture(sprite.atlasLocation(), ix, iy, size, size, sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(), 0, Color.WHITE, false);
            return;
        }
        String letter = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().substring(0, 1).toUpperCase(Locale.ROOT);
        r.centeredText(Theme.MEDIUM, letter, ix + size / 2, Theme.textY(Theme.MEDIUM, size * 0.5f, iy + size / 2), size * 0.5f, Theme.LABEL);
    }

    private void selectHotbar(BotSession session, int index) {
        BotManager.get().runAs(session, () -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return;
            player.getInventory().setSelectedSlot(index);
            player.connection.send(new ServerboundSetCarriedItemPacket(index));
        });
    }

    private void openRowMenu(String name, float mx, float my) {
        closePopovers();
        rowMenu = new RowMenu(name, mx, my);
        rowMenuIn.set(0);
    }

    private void openSlotMenu(BotSession session, int index, float mx, float my) {
        boolean same = slotMenu != null && slotMenu.index == index && slotMenu.session == session;
        closePopovers();
        if (same) return;
        slotMenu = new SlotMenu(session, index, mx, my);
        slotMenuIn.set(0);
    }

    private void openSettings(Module module, BotSession session, float sx, float sy) {
        boolean same = module == settingsModule && session.nickname().equals(settingsOwner);
        closePopovers();
        if (same) return;
        settingsModule = module;
        settingsOwner = session.nickname();
        settingsX = sx;
        settingsY = sy;
        settingsIn.set(0);
    }

    private void closePopovers() {
        rowMenu = null;
        slotMenu = null;
        pendingDelete = null;
        if (settingsModule != null) for (Component<?> c : components(settingsModule)) c.cancelInput();
        settingsModule = null;
        settingsOwner = null;
    }

    private float popoverScale(Renderer2D r, Animation animation, GuiContext context, float px, float py) {
        float t = Animation.easeOutCubic(context.animate(animation, 1, 1.6f));
        float k = 0.92f + 0.08f * Animation.easeOutBack(t);
        r.pushAlpha(t);
        r.push();
        r.translate(px, py);
        r.scale(k, k);
        r.translate(-px, -py);
        r.translate(0, (1 - t) * -6);
        return t;
    }

    private void popoverBox(Renderer2D r, float bx, float by, float w, float h) {
        r.shadow(bx, by + 4, w, h, 12, 24, 0x99000000);
        r.rect(bx, by, w, h, 12, Theme.POPOVER);
    }

    private void menuItem(GuiContext context, Renderer2D r, String key, float ix, float iy, float w, String label, int color, Runnable action) {
        boolean over = hovered(context, ix, iy, w, 28);
        float hover = animate(context, "hover:" + key, over);
        r.rect(ix, iy, w, 28, 8, Color.multiplyAlpha(color == 0 ? Color.WHITE : color, (color == 0 ? 0.06f : 0.16f) * hover));
        r.text(Theme.REGULAR, label, ix + 10 + hover * 2, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, iy + 14), Theme.LABEL_SIZE,
            color == 0 ? Color.lerp(Theme.LABEL, Theme.TEXT, hover) : Color.lerp(color, Theme.TEXT, hover * 0.4f));
        hit(ix, iy, w, 28, key, action);
    }

    private void renderRowMenu(GuiContext context, Renderer2D r, Theme theme) {
        RowMenu menu = rowMenu;
        BotSession session = BotManager.get().find(menu.name);
        BotAccount account = BotAccountStore.find(menu.name);
        boolean primary = session != null && session.isPrimary();
        if (account == null && (session == null || primary)) {
            rowMenu = null;
            return;
        }
        boolean confirm = menu.name.equals(pendingDelete) && System.currentTimeMillis() - pendingAt < CONFIRM_MS;
        int items = (primary ? 0 : 2) + (account != null ? 1 : 0);
        float w = 150;
        float h = items * 30 + 8;
        float mx = Math.clamp(menu.x, x + SIDEBAR + 8, x + WIDTH - w - 8);
        float my = Math.min(menu.y + 6, y + HEIGHT - h - 8);
        hit(x, y, WIDTH, HEIGHT, "outside", this::closePopovers);
        popoverScale(r, rowMenuIn, context, mx, my);
        popoverBox(r, mx, my, w, h);
        float iy = my + 4;
        if (!primary) {
            if (session != null) menuItem(context, r, "menu.stop", mx + 4, iy, w - 8, tr("Disconnect"), RED, () -> {
                rowMenu = null;
                stop(session);
            });
            else menuItem(context, r, "menu.start", mx + 4, iy, w - 8, tr("Connect"), theme.accent, () -> {
                rowMenu = null;
                start(menu.name);
            });
            iy += 30;
        }
        if (account != null) {
            menuItem(context, r, "menu.edit", mx + 4, iy, w - 8, capitalize(tr("edit")), 0, () -> {
                rowMenu = null;
                openDialog(menu.name);
            });
            iy += 30;
        }
        if (!primary) menuItem(context, r, "menu.delete", mx + 4, iy, w - 8, capitalize(confirm ? tr("sure?") : tr("delete")), RED, () -> confirmDelete(menu.name));
        r.pop();
        r.popAlpha();
    }

    private void renderSlotMenu(GuiContext context, Renderer2D r, Theme theme) {
        SlotMenu menu = slotMenu;
        LocalPlayer player = menu.session.player();
        if (player == null || !BotManager.get().sessions().contains(menu.session) || player.getInventory().getItem(menu.index).isEmpty()) {
            slotMenu = null;
            return;
        }
        ItemStack stack = player.getInventory().getItem(menu.index);
        boolean canWear = wearable(stack) && (menu.index < 36 || menu.index > 39);
        float w = 140;
        float h = (canWear ? 3 : 2) * 30 + 8 + 24;
        float mx = Math.clamp(menu.x - w / 2, x + SIDEBAR + 8, x + WIDTH - w - 8);
        float my = Math.min(menu.y + 6, y + HEIGHT - h - 8);
        hit(x, y, WIDTH, HEIGHT, "outside", this::closePopovers);
        popoverScale(r, slotMenuIn, context, mx + w / 2, my);
        popoverBox(r, mx, my, w, h);
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(stack.getHoverName().getString(), Theme.DESCRIPTION_SIZE, w - 20), mx + 10, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, my + 16),
            Theme.DESCRIPTION_SIZE, Theme.MUTED);
        float iy = my + 28;
        menuItem(context, r, "slot.use", mx + 4, iy, w - 8, capitalize(tr("use")), theme.accent, () -> runSlotAction(menu, "use"));
        iy += 30;
        if (canWear) {
            menuItem(context, r, "slot.wear", mx + 4, iy, w - 8, capitalize(tr("wear")), 0, () -> runSlotAction(menu, "wear"));
            iy += 30;
        }
        menuItem(context, r, "slot.drop", mx + 4, iy, w - 8, capitalize(tr("drop")), RED, () -> runSlotAction(menu, "drop"));
        r.pop();
        r.popAlpha();
    }

    private static boolean wearable(ItemStack stack) {
        var equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    private static int menuSlot(int index) {
        if (index <= 8) return 36 + index;
        if (index <= 35) return index;
        if (index <= 39) return 5 + (39 - index);
        return 45;
    }

    private void runSlotAction(SlotMenu menu, String action) {
        slotMenu = null;
        BotSession session = menu.session;
        boolean one = Minecraft.getInstance().hasControlDown();
        BotManager.get().runAs(session, () -> {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            MultiPlayerGameMode gameMode = mc.gameMode;
            if (player == null || gameMode == null) return;
            if (player.containerMenu != player.inventoryMenu) player.closeContainer();
            int containerId = player.inventoryMenu.containerId;
            int slot = menuSlot(menu.index);
            Inventory inventory = player.getInventory();
            switch (action) {
                case "drop" -> gameMode.handleContainerInput(containerId, slot, one ? 0 : 1, ContainerInput.THROW, player);
                case "wear" -> gameMode.handleContainerInput(containerId, slot, 0, ContainerInput.QUICK_MOVE, player);
                default -> {
                    if (menu.index == 40) {
                        gameMode.useItem(player, InteractionHand.OFF_HAND);
                        return;
                    }
                    if (menu.index <= 8) inventory.setSelectedSlot(menu.index);
                    else gameMode.handleContainerInput(containerId, slot, inventory.getSelectedSlot(), ContainerInput.SWAP, player);
                    gameMode.useItem(player, InteractionHand.MAIN_HAND);
                }
            }
        });
        BotLog.say(Lang.format(action.equals("drop") ? "%s dropped an item" : action.equals("wear") ? "%s put it on" : "%s used the item", session.nickname()));
    }

    private List<Component<?>> components(Module module) {
        return moduleComponents.computeIfAbsent(module.name, name -> {
            List<Component<?>> list = new ArrayList<>();
            for (Setting<?> setting : BotModuleSettings.curated(module)) {
                if (setting instanceof BooleanSetting || setting instanceof NumberSetting) list.add(Components.create(setting));
            }
            return list;
        });
    }

    private void asBot(Component<?> component, boolean store, Runnable action) {
        BotModuleSettings.with(settingsOwner, settingsModule, component.setting(), store, action);
    }

    private static boolean isEditing(Component<?> component) {
        return component.setting() instanceof NumberSetting number && SliderComponent.isHeld(number) || component.isCapturingKeys();
    }

    private void renderSettings(GuiContext context, Renderer2D r) {
        Module module = settingsModule;
        List<Component<?>> rows = components(module);
        float inner = 0;
        for (Component<?> c : rows) inner += c.height() + 6;
        float h = 48 + Math.max(inner, 24) + 8;
        settingsHeight = h;
        float bx = Math.clamp(settingsX, x + SIDEBAR + 8, x + WIDTH - POPOVER_WIDTH - 8);
        float by = Math.min(settingsY, y + HEIGHT - h - 8);
        settingsX = bx;
        settingsY = by;
        hit(x, y, WIDTH, HEIGHT, "outside", this::closePopovers);
        hit(bx, by, POPOVER_WIDTH, h, "settings.box", () -> {
        });
        popoverScale(r, settingsIn, context, bx + POPOVER_WIDTH / 2, by);
        popoverBox(r, bx, by, POPOVER_WIDTH, h);
        r.text(Theme.MEDIUM, Lang.tr(module.name), bx + 14, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, by + 20), Theme.NAME_SIZE, Theme.TEXT);
        r.text(Theme.REGULAR, Lang.format("Only for %s, your module keeps its values", settingsOwner), bx + 14, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, by + 33),
            Theme.DESCRIPTION_SIZE, Theme.MUTED);
        float rowY = by + 48;
        if (rows.isEmpty()) {
            r.text(Theme.REGULAR, tr("No settings"), bx + 14, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, rowY + 10), Theme.LABEL_SIZE, Theme.MUTED);
        }
        boolean allowed = context.hoverAllowed;
        context.hoverAllowed = allowed && !dialogOpen;
        for (Component<?> c : rows) {
            float cy = rowY;
            asBot(c, isEditing(c), () -> c.render(context, bx + 14, cy, POPOVER_WIDTH - 28));
            rowY += c.height() + 6;
        }
        context.hoverAllowed = allowed;
        r.pop();
        r.popAlpha();
    }

    private boolean overSettings(float mouseX, float mouseY) {
        return settingsModule != null && mouseX >= settingsX && mouseX < settingsX + POPOVER_WIDTH && mouseY >= settingsY && mouseY < settingsY + settingsHeight;
    }

    private void openDialog(@Nullable String nickname) {
        closePopovers();
        dialogOpen = true;
        dialogIn.set(0);
        editing = nickname;
        BotAccount account = nickname == null ? null : BotAccountStore.find(nickname);
        nick.text = nickname == null ? "" : nickname;
        password.text = account == null ? "" : account.password;
        proxyChoice = account == null || account.proxy == null ? "" : account.proxy;
        proxyOpen = false;
        focus(nickname == null ? nick : password);
    }

    private void closeDialog() {
        dialogOpen = false;
        proxyOpen = false;
        editing = null;
        nick.focused = false;
        password.focused = false;
    }

    private void renderDialog(GuiContext context, Renderer2D r, Theme theme) {
        float open = Animation.easeOutCubic(context.animate(dialogIn, 1, 1.4f));
        r.rect(x, y, WIDTH, HEIGHT, RADIUS, Color.withAlpha(Color.BLACK, 0.55f * open));
        hit(x, y, WIDTH, HEIGHT, "dialog.backdrop", () -> {
        });
        float dx = x + SIDEBAR + (MAIN - DIALOG_WIDTH) / 2;
        float dy = y + (HEIGHT - DIALOG_HEIGHT) / 2;
        float k = 0.9f + 0.1f * Animation.easeOutBack(open);
        r.pushAlpha(open);
        r.push();
        r.translate(dx + DIALOG_WIDTH / 2, dy + DIALOG_HEIGHT / 2);
        r.scale(k, k);
        r.translate(-(dx + DIALOG_WIDTH / 2), -(dy + DIALOG_HEIGHT / 2));
        r.shadow(dx, dy + 8, DIALOG_WIDTH, DIALOG_HEIGHT, 14, 40, 0xAA000000);
        r.rect(dx, dy, DIALOG_WIDTH, DIALOG_HEIGHT, 14, Theme.POPOVER);
        float pad = 18;
        r.text(Theme.BOLD, tr(editing == null ? "Add bot" : "Edit bot"), dx + pad, Theme.baseline(Theme.BOLD, 14, dy + 30), 14, Theme.TEXT);
        r.text(Theme.REGULAR, tr("An offline nick, saved in the list"), dx + pad, Theme.baseline(Theme.REGULAR, Theme.DESCRIPTION_SIZE, dy + 46), Theme.DESCRIPTION_SIZE, Theme.MUTED);

        float fieldW = DIALOG_WIDTH - pad * 2;
        float fy = dy + 62;
        float randomW = 90;
        nick.render(context, r, dx + pad, fy, fieldW - randomW - 8, FIELD_HEIGHT);
        hit(dx + pad, fy, fieldW - randomW - 8, FIELD_HEIGHT, "dialog.nick", () -> {
            if (editing == null) focus(nick);
        });
        button(context, r, "dialog.random", dx + pad + fieldW - randomW, fy, randomW, FIELD_HEIGHT, null, tr("random"), 0, editing == null && !proxyOpen,
            () -> nick.text = BotAccountStore.generate());
        fy += FIELD_HEIGHT + 10;
        password.render(context, r, dx + pad, fy, fieldW, FIELD_HEIGHT);
        hit(dx + pad, fy, fieldW, FIELD_HEIGHT, "dialog.password", () -> focus(password));
        fy += FIELD_HEIGHT + 10;
        renderProxyBox(context, r, dx + pad, fy, fieldW);

        float by = dy + DIALOG_HEIGHT - pad - 32;
        float bw = (fieldW - 8) / 2;
        button(context, r, "dialog.cancel", dx + pad, by, bw, 32, null, tr("cancel"), 0, !proxyOpen, this::closeDialog);
        button(context, r, "dialog.done", dx + pad + bw + 8, by, bw, 32, null, tr("done"), theme.accent, !proxyOpen, this::saveDialog);
        if (proxyOpen) renderProxyList(context, r, theme, dx + pad, fy + FIELD_HEIGHT + 4, fieldW);
        r.pop();
        r.popAlpha();
    }

    private void renderProxyBox(GuiContext context, Renderer2D r, float bx, float by, float w) {
        boolean over = !proxyOpen && hovered(context, bx, by, w, FIELD_HEIGHT);
        float hover = animate(context, "proxy.box", over);
        float open = animate(context, "proxy.open", proxyOpen);
        r.rect(bx, by, w, FIELD_HEIGHT, 8, Color.lerp(Theme.FIELD, 0x14FFFFFF, Math.max(hover * 0.6f, open)));
        String label = tr("Proxy");
        r.text(Theme.REGULAR, label, bx + 11, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, by + FIELD_HEIGHT / 2), Theme.LABEL_SIZE, Theme.MUTED);
        float valueX = bx + 11 + Theme.REGULAR.width(label, Theme.LABEL_SIZE) + 8;
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(proxyName(proxyChoice), Theme.LABEL_SIZE, bx + w - 30 - valueX), valueX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, by + FIELD_HEIGHT / 2),
            Theme.LABEL_SIZE, Theme.TEXT);
        Icons.chevron(r, bx + w - 16, by + FIELD_HEIGHT / 2, 7, open, Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(hover, open)));
        hit(bx, by, w, FIELD_HEIGHT, "proxy.box", () -> {
            proxyOpen = !proxyOpen;
            if (proxyOpen) proxyIn.set(0);
        });
    }

    private List<String[]> proxyOptions() {
        List<String[]> options = new ArrayList<>();
        ProxyEntry active = Proxies.active();
        options.add(new String[] { "", tr("as the client"), active == null ? tr("direct") : active.label() });
        options.add(new String[] { BotAccount.NO_PROXY, tr("none"), "" });
        for (ProxyEntry entry : Proxies.all()) {
            String address = entry.host + ":" + entry.port;
            options.add(new String[] { entry.name, entry.name == null || entry.name.isBlank() ? address : entry.name, address });
        }
        return options;
    }

    private void renderProxyList(GuiContext context, Renderer2D r, Theme theme, float lx, float ly, float w) {
        List<String[]> options = proxyOptions();
        float t = Animation.easeOutCubic(context.animate(proxyIn, 1, 1.6f));
        float row = 30;
        float full = Math.min(options.size(), PROXY_VISIBLE) * row + 8;
        float h = full * t;
        float overflow = Math.max(0, options.size() * row + 8 - full);
        proxyScrollTarget = Math.clamp(proxyScrollTarget, 0, overflow);
        float scroll = context.animate(proxyScroll, proxyScrollTarget, 1.5f);
        proxyX = lx;
        proxyY = ly;
        proxyW = w;
        proxyH = full;
        hit(x, y, WIDTH, HEIGHT, "proxy.outside", () -> proxyOpen = false);
        hit(lx, ly, w, h, "proxy.list", () -> {
        });
        r.pushAlpha(t);
        popoverBox(r, lx, ly, w, h);
        r.pushClip(lx, ly, w, h, 12);
        float iy = ly + 4 - scroll;
        for (String[] option : options) {
            if (iy + row >= ly && iy <= ly + h) {
                String value = option[0] == null ? "" : option[0];
                boolean current = value.equals(proxyChoice);
                String key = "proxy:" + value;
                boolean visible = iy >= ly && iy + row - 2 <= ly + h;
                boolean over = visible && context.isHovered(lx + 4, iy, w - 8, row - 2);
                float hover = animate(context, "hover:" + key, over);
                r.rect(lx + 4, iy, w - 8, row - 2, 8, current ? Color.multiplyAlpha(theme.accent, 0.22f + 0.1f * hover) : Color.withAlpha(Color.WHITE, 0.06f * hover));
                float cy = iy + (row - 2) / 2;
                if (current) Icons.check(r, lx + 16, cy, 8, 1, theme.accent);
                r.text(Theme.REGULAR, Theme.REGULAR.trim(option[1], Theme.LABEL_SIZE, w * 0.55f), lx + 28, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, cy), Theme.LABEL_SIZE,
                    current ? Theme.TEXT : Color.lerp(Theme.LABEL, Theme.TEXT, hover));
                if (!option[2].isEmpty()) {
                    String detail = Theme.REGULAR.trim(option[2], Theme.HINT_SIZE, w * 0.35f);
                    r.text(Theme.REGULAR, detail, lx + w - 12 - Theme.REGULAR.width(detail, Theme.HINT_SIZE), Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, cy), Theme.HINT_SIZE, Theme.MUTED);
                }
                if (visible && t > 0.6f) hit(lx + 4, iy, w - 8, row - 2, key, () -> {
                    proxyChoice = value;
                    proxyOpen = false;
                });
            }
            iy += row;
        }
        r.popClip();
        if (overflow > 0) {
            float thumb = Math.max(16, full * full / (full + overflow));
            r.rect(lx + w - 5, ly + (full - thumb) * (scroll / overflow), 2, thumb * t, 1, 0x40FFFFFF);
        }
        r.popAlpha();
    }

    private static String proxyName(String choice) {
        if (choice.isEmpty()) return tr("as the client");
        if (choice.equals(BotAccount.NO_PROXY)) return tr("none");
        return choice;
    }

    private void saveDialog() {
        String name = editing != null ? editing : nick.text.trim();
        if (name.length() < 3) {
            BotLog.say(tr("Nick shorter than 3 characters"));
            return;
        }
        BotAccount account = BotAccountStore.add(name);
        if (account == null) {
            BotLog.say(tr("Invalid nick: 3-16 characters, only a-z, 0-9 and _"));
            return;
        }
        String pass = password.text.trim();
        String proxy = proxyChoice;
        BotAccountStore.update(account.nickname, a -> {
            a.password = pass;
            a.proxy = proxy;
        });
        BotLog.say(Lang.format(editing == null ? "Added %s" : "Saved %s", account.nickname));
        if (editing == null && BotManager.get().find(account.nickname) == null) {
            selectedIdle = account.nickname;
            selected = null;
        }
        closeDialog();
    }

    private static void start(String name) {
        BotAccount account = BotAccountStore.find(name);
        if (account != null && !BotManager.get().start(account, false)) BotLog.say(BotLog.last());
    }

    private void stop(BotSession session) {
        if (session.isPrimary()) return;
        BotManager.get().stop(session, true);
        if (selected == session) selected = null;
    }

    private void confirmDelete(String name) {
        long now = System.currentTimeMillis();
        if (!name.equals(pendingDelete) || now - pendingAt >= CONFIRM_MS) {
            pendingDelete = name;
            pendingAt = now;
            return;
        }
        closePopovers();
        BotManager manager = BotManager.get();
        BotSession session = manager.find(name);
        if (session != null && session.isPrimary()) {
            BotLog.say(tr("The main account cannot be deleted"));
            return;
        }
        if (session != null) manager.stop(session, false);
        if (selected == session) selected = null;
        if (name.equals(selectedIdle)) selectedIdle = null;
        BotAccountStore.remove(name);
        BotLog.say(Lang.format("Removed %s", name));
    }

    private void focus(TextField field) {
        nick.focused = false;
        password.focused = false;
        field.focused = true;
    }

    private @Nullable TextField focused() {
        if (!dialogOpen) return null;
        if (nick.focused && editing == null) return nick;
        return password.focused ? password : null;
    }

    void selectTab(int next) {
        if (next == tab) {
            iconBounce.kick(6);
            return;
        }
        closePopovers();
        returnCarried();
        lastTab = tab;
        tab = next;
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    public int mouseClicked(GuiContext context, float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) {
            closePopovers();
            if (dialogOpen) closeDialog();
            return NONE;
        }
        if (overSettings(mouseX, mouseY) && !dialogOpen) {
            componentUsed = false;
            for (Component<?> c : components(settingsModule)) asBot(c, true, () -> componentUsed |= c.mouseClicked(mouseX, mouseY, button));
            if (componentUsed) return HANDLED;
        }
        if (tab == INVENTORY && !popoverOpen() && mouseX >= x + SIDEBAR) {
            int result = inventoryClick(mouseX, mouseY, button);
            if (result >= 0) return result;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (dialogOpen) return HANDLED;
            Hit hit = topHit(lastRightHits, mouseX, mouseY);
            if (hit != null && !overSettings(mouseX, mouseY)) hit.action().run();
            else closePopovers();
            return HANDLED;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return HANDLED;
        nick.focused = false;
        password.focused = false;
        chatInput.focused = false;
        Hit hit = topHit(lastHits, mouseX, mouseY);
        if (hit != null) {
            presses.computeIfAbsent(hit.key(), k -> new Spring(0)).kick(6);
            back = false;
            hit.action().run();
            if (back) {
                back = false;
                return BACK;
            }
            return HANDLED;
        }
        boolean header = mouseY < y + 70 && mouseX >= x + SIDEBAR;
        return header || mouseX < x + SIDEBAR ? DRAG : HANDLED;
    }

    private static @Nullable Hit topHit(List<Hit> list, float mouseX, float mouseY) {
        for (int i = list.size() - 1; i >= 0; i--) {
            Hit h = list.get(i);
            if (mouseX >= h.x() && mouseX < h.x() + h.w() && mouseY >= h.y() && mouseY < h.y() + h.h()) return h;
        }
        return null;
    }

    public void mouseReleased(float mouseX, float mouseY, int button) {
        if (tab == INVENTORY) inventoryRelease(mouseX, mouseY, button);
        if (settingsModule == null) return;
        for (Component<?> c : components(settingsModule)) asBot(c, true, () -> c.mouseReleased(mouseX, mouseY, button));
    }

    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        if (dialogOpen) {
            if (proxyOpen && mouseX >= proxyX && mouseX < proxyX + proxyW && mouseY >= proxyY && mouseY < proxyY + proxyH) proxyScrollTarget -= (float) amount * 30;
            return true;
        }
        if (overSettings(mouseX, mouseY)) {
            for (Component<?> c : components(settingsModule)) asBot(c, true, () -> c.mouseScrolled(mouseX, mouseY, amount));
            return true;
        }
        if (mouseX < x + SIDEBAR) {
            selectTab(Math.clamp(tab + (amount < 0 ? 1 : -1), 0, ICON_TABS.length - 1));
            return true;
        }
        if (tab == INVENTORY && hotbarSession != null && mouseX >= hotbarX && mouseX < hotbarX + 9 * (INV_SLOT + INV_GAP) && mouseY >= hotbarY && mouseY < hotbarY + INV_SLOT) {
            LocalPlayer bot = hotbarSession.player();
            if (bot != null) selectHotbar(hotbarSession, Math.floorMod(bot.getInventory().getSelectedSlot() + (amount < 0 ? 1 : -1), 9));
            return true;
        }
        if (tab == BOTS && boxMode == BOX_CHAT && selected != null && mouseX >= chatArea[0] && mouseX < chatArea[0] + chatArea[2] && mouseY >= chatArea[1]
            && mouseY < chatArea[1] + chatArea[3]) {
            chatScrollTarget = Math.clamp(chatScrollTarget + (float) amount * 22, 0, chatMax);
            return true;
        }
        if (tab == BOTS && mouseX < x + SIDEBAR + PAD + LIST_WIDTH + 6) listScrollTarget -= (float) amount * 40;
        return true;
    }

    public boolean keyPressed(int key, boolean control) {
        if (settingsModule != null) {
            for (Component<?> c : components(settingsModule)) {
                if (c.isCapturingKeys()) {
                    componentUsed = false;
                    asBot(c, true, () -> componentUsed = c.keyPressed(key));
                    return componentUsed;
                }
            }
        }
        if (dialogOpen) return dialogKey(key, control);
        if (chatInput.focused) {
            if (selected == null || tab != BOTS || boxMode != BOX_CHAT) chatInput.focused = false;
            else {
                if (Keys.isEnter(key)) sendChat();
                else chatInput.keyPressed(key, control);
                return true;
            }
        }
        if (key == InputConstants.KEY_ESCAPE && (rowMenu != null || slotMenu != null || settingsModule != null)) {
            closePopovers();
            return true;
        }
        if (inventoryKey(key)) return true;
        if (key == InputConstants.KEY_TAB) {
            selectTab((tab + 1) % ICON_TABS.length);
            return true;
        }
        return false;
    }

    private boolean dialogKey(int key, boolean control) {
        if (key == InputConstants.KEY_ESCAPE) {
            if (proxyOpen) proxyOpen = false;
            else closeDialog();
            return true;
        }
        if (Keys.isEnter(key)) {
            saveDialog();
            return true;
        }
        TextField field = focused();
        if (key == InputConstants.KEY_TAB) {
            focus(field == nick || editing != null ? password : nick);
            return true;
        }
        if (field != null) field.keyPressed(key, control);
        return true;
    }

    public void charTyped(int codepoint) {
        if (settingsModule != null) {
            for (Component<?> c : components(settingsModule)) {
                if (c.isCapturingKeys()) {
                    asBot(c, true, () -> c.charTyped(codepoint));
                    return;
                }
            }
        }
        if (chatInput.focused && !dialogOpen) {
            chatInput.charTyped(codepoint);
            return;
        }
        TextField field = focused();
        if (field != null) field.charTyped(codepoint);
    }

    public boolean capturesKeys() {
        return popoverOpen() || chatInput.focused;
    }

    public void cancelInput() {
        closePopovers();
        closeDialog();
        chatInput.focused = false;
        view.release();
        previewUntil = 0;
        returnCarried();
    }
}
