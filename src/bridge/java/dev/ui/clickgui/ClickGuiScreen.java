package dev.ui.clickgui;

import dev.features.browser.BrowserPanel;
import dev.features.bots.ui.BotsPanel;
import dev.features.music.MusicPanel;
import dev.features.recorder.RecorderPanel;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.GuiPrefs;
import dev.ui.kit.Icons;
import dev.ui.kit.Keys;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Sakura;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import dev.ui.kit.Notifier;
import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.event.render.RenderOverlayEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.features.visuals.screen.ClickGui;
import dev.core.event.bus.EventHandler;
import dev.core.event.bus.EventPriority;
import dev.gfx.canvas.Icon;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.core.config.Profile;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class ClickGuiScreen extends Screen implements Notifier, PopoverHost {
    private static final float SIDEBAR_COLLAPSED = 63;
    private static final float SIDEBAR_EXPANDED = 172;
    private static final float ICON_X = SIDEBAR_COLLAPSED / 2;
    private static final float LABEL_X = 54;
    private static final float MAIN_WIDTH = 665;
    private static final float WINDOW_HEIGHT = 491;
    private static final float RADIUS = 15;
    private static final float CULL_MARGIN = 30;
    private static final float CONTENT_X = 24;
    private static final float CONTENT_TOP = 74;
    private static final float COLUMN_WIDTH = 303;
    private static final float COLUMN_GAP = 12;
    private static final float CARD_GAP = 6;
    private static final float SEARCH_X = 452;
    private static final float SEARCH_Y = 25;
    private static final float SEARCH_WIDTH = 190;
    private static final float SEARCH_HEIGHT = 32;
    private static final float ICON_TOP = 143;
    private static final float ICON_STEP = 46;
    private static final float ICON_SIZE = 14;
    private static final float ICON_CENTER = ICON_TOP + 2 * ICON_STEP;
    private static final float ICON_MIN = 76;
    private static final float ICON_MAX = 388;
    private static final float AVATAR_Y = 459;
    private static final float AVATAR_RADIUS = 16;
    private static final int MAX_SEARCH_LENGTH = 24;
    private static final long NOTICE_MS = 2200;

    private enum Kind { CATEGORY, FAVORITES, RECENT, SKINS, SCRIPTS, COSMETICS, SETTINGS }

    private record Page(@Nullable Category category, String title, Kind kind) {
        boolean isSettings() {
            return kind == Kind.SETTINGS;
        }

        boolean cosmetics() {
            return kind == Kind.COSMETICS;
        }

        boolean skins() {
            return kind == Kind.SKINS;
        }

        boolean custom() {
            return kind == Kind.COSMETICS || kind == Kind.SKINS;
        }

        boolean isList() {
            return kind == Kind.FAVORITES || kind == Kind.RECENT;
        }
    }

    private final ClickGui module;
    private final Theme theme = new Theme();
    private final GuiContext context = new GuiContext();
    private final Particles particles = new Particles();
    private final List<Page> pages = new ArrayList<>();
    private final Map<Module, ModuleCard> cards = new HashMap<>();
    private final ConfigCard configCard;
    private final ThemeCard themeCard;
    private final RotationCard rotationCard = new RotationCard();
    private final CosmeticsPage cosmeticsPage = new CosmeticsPage();
    private final SkinsPage skinsPage = new SkinsPage();
    private final dev.ui.clickgui.scripts.ScriptEditorOverlay scriptEditor = new dev.ui.clickgui.scripts.ScriptEditorOverlay();
    private final Map<String, ModuleCard> scriptPlaceholders = new HashMap<>();
    private final dev.ui.clickgui.scripts.ScriptConsole scriptConsole = new dev.ui.clickgui.scripts.ScriptConsole();
    private final Animation consoleHover = new Animation(0);
    private final Animation consoleShown = new Animation(0);
    private final Animation folderHover = new Animation(0);
    private final Animation folderShown = new Animation(0);
    private List<String> scriptNames = new ArrayList<>();
    private long scriptNamesAt;
    private final Animation searchClearHover = new Animation(0);
    private final Matrix3x2f transform = new Matrix3x2f();
    private final Matrix3x2f inverse = new Matrix3x2f();
    private final Vector2f mouse = new Vector2f();

    private final Animation closeProgress = new Animation(0);
    private final Animation searchFocus = new Animation(0);
    private final Animation searchHover = new Animation(0);
    private final Animation tooltipAnimation = new Animation(0);
    private final Animation noticeAnimation = new Animation(0);
    private final Animation scroll = new Animation(0);
    private final Animation scrollbar = new Animation(0);
    private final Animation avatarHover = new Animation(0);
    private final Spring indicatorTop = new Spring(0);
    private final dev.ui.kit.SantaHat logoHat = new dev.ui.kit.SantaHat();
    private final dev.ui.kit.SantaHat avatarHat = new dev.ui.kit.SantaHat();
    private final Spring indicatorBottom = new Spring(0);
    private final Spring iconBounce = new Spring(0);
    private final Spring avatarSpin = new Spring(0);
    private final Spring searchWiggle = new Spring(0);
    private final Spring noticePop = new Spring(0);
    private final List<Animation> iconHovers = new ArrayList<>();
    private final List<Integer> sidebar = new ArrayList<>();
    private final Animation listFlip = new Animation(0);
    private final Animation avatarSelected = new Animation(0);
    private final Animation listTabsShown = new Animation(0);
    private final Animation listTabsSlide = new Animation(0);
    private final Animation listTabsHover = new Animation(0);
    private float sidebarWidth = GuiPrefs.sidebarExpanded() ? SIDEBAR_EXPANDED : SIDEBAR_COLLAPSED;
    private final Animation sidebarExpand = new Animation(GuiPrefs.sidebarExpanded() ? 1 : 0);
    private final Spring sidebarSpring = new Spring(GuiPrefs.sidebarExpanded() ? 1 : 0);
    private final Animation handleRipple = new Animation(0);
    private float languageTime = -1;
    private boolean languagePending;
    private static final float LANGUAGE_SWAP = 0.16f;
    private static final float LANGUAGE_END = 0.5f;
    private final Animation sidebarHover = new Animation(0);
    private final Animation logoHover = new Animation(0);
    private final List<Animation> rowHovers = new ArrayList<>();
    private float iconTop = ICON_TOP;
    private float iconStep = ICON_STEP;

    private static final float FILTER_GAP = 8;
    private boolean onlyEnabled;
    private final java.util.Set<ModuleCard> kept = new java.util.HashSet<>();
    private final Animation filterShown = new Animation(0);
    private final Animation filterHover = new Animation(0);
    private final Animation filterOn = new Animation(0);
    private final Spring filterPop = new Spring(0);
    private final Animation foldHover = new Animation(0);
    private final Animation foldShown = new Animation(0);
    private final Animation foldFlip = new Animation(0);
    private final Spring foldPop = new Spring(0);
    private final Animation langHover = new Animation(0);
    private final Animation langSlot = new Animation(2);
    private final Animation langRoll = new Animation(1);
    private final Spring langPop = new Spring(0);
    private String langPrevious = "";
    private float langX = foldX(-(FILTER_GAP + SEARCH_HEIGHT));
    private boolean shadowElsewhere;
    private List<Module> recentSnapshot = new ArrayList<>();
    private List<Module> favoritesSnapshot = new ArrayList<>();

    private final Sakura backgroundPetals = new Sakura();
    private final Sakura effectPetals = new Sakura();
    private boolean prewarmed;
    private float glassFade = 1;

    private final MusicPanel music = new MusicPanel((message, error) -> notify(message, error));
    private final RecorderPanel recorder = new RecorderPanel();
    private float recorderTime;
    private final Spring musicShift = new Spring(0);
    private float musicTarget;
    private float shownShift;
    private float musicTime;
    private boolean gesturing;
    private float gestureStartX;
    private float gestureBase;
    private float gestureValue;
    private final BrowserPanel browser = new BrowserPanel();
    private final BotsPanel bots = new BotsPanel();
    private final Spring verticalShift = new Spring(0);
    private float verticalTarget;
    private float browserTime;
    private float botsTime;
    private float gestureStartY;
    private float verticalBase;
    private float verticalValue;
    private int gestureAxis;
    private boolean overview;
    private final Animation overviewShown = new Animation(0);
    private final Animation[] cardHovers = { new Animation(0), new Animation(0), new Animation(0), new Animation(0), new Animation(0) };
    private final Spring[] cardPops = { new Spring(0), new Spring(0), new Spring(0), new Spring(0), new Spring(0) };
    private static final int CARD_MENU = 0, CARD_MUSIC = 1, CARD_RECORDER = 2, CARD_BOTS = 3, CARD_BROWSER = 4;
    private static final String[] CARD_NAMES = { "Modules", "Music", "Recorder", "Bots", "Browser" };
    private final float[][] cardRects = new float[5][4];

    private static final String[][] TUTORIAL = {
        { "Pages", "Categories, your favorites, the modules used last and the settings" },
        { "Search", "Ctrl F finds any module. The dot next to it shows only the enabled ones" },
        { "Module card", "Left click turns it on, right click opens its menu, the arrow shows the settings" },
        { "Binds", "Click the key and press a new one, right click for hold or toggle" },
    };
    private boolean tutorialPending;
    private int tutorialStep = -1;
    private int tutorialShownStep;
    private boolean tutorialPlaced;
    private final Animation tutorialAlpha = new Animation(0);
    private final Animation ringX = new Animation(0);
    private final Animation ringY = new Animation(0);
    private final Animation ringWidth = new Animation(0);
    private final Animation ringHeight = new Animation(0);
    private final Animation tutorialNextHover = new Animation(0);
    private final Animation tutorialSkipHover = new Animation(0);
    private final Spring tutorialPop = new Spring(0);
    private final float[] bubble = new float[4];
    private final float[] nextButton = new float[4];
    private final float[] skipButton = new float[4];
    private int gestureHintsSeen;
    private int musicHintsSeen;
    private boolean gestureHintCounted;
    private boolean musicHintCounted;
    private float gestureHintClock;
    private float musicHintClock;
    private final Animation gestureHint = new Animation(0);
    private final Animation musicHint = new Animation(0);

    private float openTime;
    private float unrollTime;
    private float pageTime = 10;
    private float time;
    private float sparkleTimer;
    private boolean closing;
    private boolean closeRequested;
    private boolean justOpened;
    private long lastFrame;

    private int page;
    private int previousPage = -1;
    private String search = "";
    private String shownTitle = "";
    private String previousTitle = "";
    private String previousSubtitle = "";
    private String subtitle = "";
    private String subtitleBefore = "";
    private final Animation subtitleSwap = new Animation(1);
    private float titleTime = 10;
    private float scrollTarget;
    private float contentHeight;
    private float windowX = Float.NaN;
    private float windowY = Float.NaN;
    private boolean dragging;
    private float dragX;
    private float dragY;
    private boolean searchFocused;

    private final List<ModuleCard> shown = new ArrayList<>();
    private final List<ModuleCard> leaving = new ArrayList<>();
    private final Map<ModuleCard, Integer> columns = new HashMap<>();
    private String layoutKey = "";

    private @Nullable Popover popover;
    private @Nullable Popover closingPopover;
    private final Animation popoverOpen = new Animation(0);
    private final Animation closingPopoverOpen = new Animation(0);

    private @Nullable String tooltipTitle;
    private @Nullable String tooltipText;
    private float tooltipTime;
    private String notice = "";
    private boolean noticeError;
    private long noticeAt;

    public ClickGuiScreen(ClickGui module) {
        super(Component.literal("ClickGUI"));
        this.module = module;

        boolean pizza = module.mode.is("CherryPizza");
        for (Category category : Category.values()) {
            boolean pizzaPage = category == Category.LEGITBOT || category == Category.RAGEBOT;
            if (pizza ? category == Category.COMBAT : pizzaPage) continue;
            if (pizza && (category == Category.MOVEMENT || category == Category.PLAYER)) continue;
            if (Icons.category(category) == null && pageModules(category, pizza).isEmpty()) continue;
            pages.add(new Page(category, category.displayName, Kind.CATEGORY));
        }
        pages.add(new Page(null, "Favorites", Kind.FAVORITES));
        pages.add(new Page(null, "Recent", Kind.RECENT));
        if (pizza) pages.add(new Page(null, "Skins", Kind.SKINS));
        pages.add(new Page(null, "Scripts", Kind.SCRIPTS));
        pages.add(new Page(null, "Cosmetics", Kind.COSMETICS));
        pages.add(new Page(null, "Settings", Kind.SETTINGS));
        for (int i = 0; i < pages.size(); i++) {
            Kind kind = pages.get(i).kind();
            if (kind != Kind.RECENT && kind != Kind.SETTINGS) sidebar.add(i);
        }
        for (int i = 0; i < sidebar.size(); i++) {
            iconHovers.add(new Animation(0));
            rowHovers.add(new Animation(0));
        }

        float span = (sidebar.size() - 1) * ICON_STEP;
        float top = ICON_CENTER - span / 2;
        if (top >= ICON_MIN && top + span <= ICON_MAX) {
            iconTop = top;
            iconStep = ICON_STEP;
        } else {
            iconTop = ICON_MIN;
            iconStep = (ICON_MAX - ICON_MIN) / Math.max(1, sidebar.size() - 1);
        }

        configCard = new ConfigCard(Ruhtles.CONFIGS, this, this);
        themeCard = new ThemeCard(module);
        indicatorTop.set(iconY(0) - 18);
        indicatorBottom.set(iconY(0) + 18);
        shownTitle = Lang.tr(pages.get(0).title());
    }

    private ModuleCard cardFor(Module module) {
        return cards.computeIfAbsent(module, key -> {
            ModuleCard card = new ModuleCard(key);
            card.openModule = this::openModule;
            card.notifier = this;
            return card;
        });
    }

    private boolean hasCard(Module candidate) {
        if (candidate instanceof dev.scripting.ScriptModule) return true;
        Category category = candidate.category;
        return module.mode.is("CherryPizza") ? category != Category.COMBAT : category != Category.LEGITBOT && category != Category.RAGEBOT;
    }

    @Override
    public void notify(String message, boolean error) {
        notice = message;
        noticeError = error;
        noticeAt = System.currentTimeMillis();
        noticePop.kick(8);
        dev.features.visuals.world.Sounds.notification(error);
    }

    @Override
    public void added() {
        closing = false;
        closeRequested = false;
        justOpened = true;
        lastFrame = 0;
        openTime = 0;
        pageTime = 0;
        titleTime = 0;
        previousTitle = "";
        closeProgress.set(0);
        dragging = false;
        gesturing = false;
        musicTarget = 0;
        musicShift.set(0);
        shownShift = 0;
        verticalTarget = 0;
        verticalShift.set(0);
        prewarmed = false;
        effectPetals.clear();
        recentSnapshot = GuiPrefs.recent();
        favoritesSnapshot = GuiPrefs.favorites();
        tutorialPending = !GuiPrefs.tutorialDone();
        tutorialStep = -1;
        tutorialAlpha.set(0);
        gestureHintsSeen = GuiPrefs.gestureHints();
        musicHintsSeen = GuiPrefs.musicHints();
        gestureHintCounted = false;
        musicHintCounted = false;
        gestureHintClock = 0;
        musicHintClock = 0;
        gestureHint.set(0);
        musicHint.set(0);
        Ruhtles.EVENT_BUS.subscribe(this);
        dev.features.visuals.world.Sounds.guiOpened();
        minecraft.textInputManager().startTextInput(this);
        if (openBotsNext) {
            openBotsNext = false;
            setVertical(-1);
        }
    }

    /** Set before opening the menu to land on the bots card (the .bot command). */
    public static boolean openBotsNext;

    /** Slides an open menu to the bots card. */
    public void showBots() {
        setVertical(-1);
    }

    @Override
    public void removed() {
        closing = true;
        popover = null;
        closingPopover = null;
        particles.clear();
        backgroundPetals.clear();
        effectPetals.clear();
        for (ModuleCard card : cards.values()) card.cancelInput();
        Ruhtles.EVENT_BUS.unsubscribe(this);
        minecraft.textInputManager().stopTextInput(this);
        module.setEnabled(false);
        Ruhtles.CONFIGS.saveIfDirty();
    }

    public void requestClose() {
        if (!closing) dev.features.visuals.world.Sounds.guiClosed();
        closing = true;
        close();
    }

    @Override
    public void onClose() {
        requestClose();
    }

    @Override
    public void tick() {
        justOpened = false;
        if (closeRequested) minecraft.gui.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        if (minecraft.level == null) extractPanorama(graphics, a);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        dev.gfx.world.PlayerPreview.extract(graphics);
        dev.gfx.world.WeaponPreview.extract(graphics);
    }

    private static List<Module> pageModules(Category category, boolean pizza) {
        return GuiPrefs.sorted(category.name(), pageModulesUnsorted(category, pizza));
    }

    private static List<Module> pageModulesUnsorted(Category category, boolean pizza) {
        if (!pizza) return Ruhtles.MODULES.get(category);
        Module backtrack = Ruhtles.MODULES.get(dev.features.player.Backtrack.class);
        if (category == Category.RAGEBOT) {
            List<Module> list = new ArrayList<>(Ruhtles.MODULES.get(Category.RAGEBOT));
            list.add(backtrack);
            return list;
        }
        if (category != Category.MISC) return Ruhtles.MODULES.get(category);
        List<Module> list = new ArrayList<>(Ruhtles.MODULES.get(Category.MISC));
        list.addAll(Ruhtles.MODULES.get(Category.MOVEMENT));
        list.addAll(Ruhtles.MODULES.get(Category.PLAYER));
        list.remove(backtrack);
        list.removeIf(m -> !Ruhtles.MODULES.available(m));
        return list;
    }

    public boolean typing() {
        if (searchFocused || configCard.isCapturingKeys()) return true;
        if (popover instanceof SettingsPopover panel && panel.isCapturingKeys()) return true;
        if (popover instanceof PresetsPopover presets && presets.isCapturingKeys()) return true;
        if (popover instanceof TextPromptPopover) return true;
        if (scriptEditor.visible()) return true;
        for (ModuleCard card : cards.values()) {
            if (card.isCapturingKeys()) return true;
        }
        return false;
    }

    public void openSettings() {
        select(pages.size() - 1);
    }

    private boolean showsRotations() {
        return !module.mode.is("CherryPizza");
    }

    private float rotationSpace() {
        return showsRotations() ? rotationCard.height() + CARD_GAP : 0;
    }

    private @org.jspecify.annotations.Nullable ModuleCard soundsCard() {
        return cardFor(Ruhtles.MODULES.get(dev.features.visuals.world.Sounds.class));
    }

    /** Performance belongs where people look for it, not buried in Misc, so it sits on the settings page too. */
    private @org.jspecify.annotations.Nullable ModuleCard performanceCard() {
        return cardFor(Ruhtles.MODULES.get(dev.features.misc.Optimization.class));
    }

    @Override
    public void toggle(Popover next) {
        if (popover != null && popover.owner() == next.owner()) {
            close();
            return;
        }

        close();
        popover = next;
        popoverOpen.set(0);
    }

    @Override
    public void close() {
        if (popover == null) return;
        closingPopover = popover;
        closingPopoverOpen.set(popoverOpen.get());
        popover = null;
    }

    @Override
    public @Nullable Popover current() {
        return popover;
    }

    public void showCategory(Category category) {
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).category() == category) select(i);
        }
    }

    public void showCosmetics() {
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).cosmetics()) select(i);
        }
    }

    public void focusSearch() {
        if (!searchFocused) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SEARCH);
        searchFocused = true;
        searchWiggle.kick(6);
    }

    public void showMusic(int page) {
        setMusic(true);
        music.selectTab(page);
    }

    public void showSettings() {
        select(pages.size() - 1);
    }

    public void showBrowser() {
        setMusic(false);
        setVertical(1);
    }

    private static final float DRAG_START = 4;
    private static final float SETTLE_SECONDS = 0.6f;
    private @Nullable ModuleCard pressCard;
    private float pressX;
    private float pressY;
    private @Nullable ModuleCard dragCard;
    private float dragOffsetX;
    private float dragOffsetY;
    private float dragDrawX;
    private float dragDrawY;
    private float dragSlotX;
    private float dragSlotY;
    private float settleTime = 10;
    private final Animation dragLift = new Animation(0);

    private boolean canDrag() {
        return currentPage().kind() == Kind.CATEGORY && search.isEmpty() && !onlyEnabled && !closing && !inMusic();
    }

    private static float[] masonry(List<ModuleCard> order) {
        float[] slots = new float[order.size() * 2];
        float left = 0;
        float right = 0;
        for (int i = 0; i < order.size(); i++) {
            float h = order.get(i).height();
            if (right < left - 0.5f) {
                slots[i * 2] = COLUMN_WIDTH + COLUMN_GAP;
                slots[i * 2 + 1] = right;
                right += h + CARD_GAP;
            } else {
                slots[i * 2] = 0;
                slots[i * 2 + 1] = left;
                left += h + CARD_GAP;
            }
        }
        return slots;
    }

    private void reorderForDrag(float wantX, float wantY) {
        List<ModuleCard> others = new ArrayList<>(shown);
        others.remove(dragCard);
        float best = Float.MAX_VALUE;
        List<ModuleCard> bestOrder = shown;
        for (int i = 0; i <= others.size(); i++) {
            List<ModuleCard> order = new ArrayList<>(others);
            order.add(i, dragCard);
            float[] slots = masonry(order);
            float dx = slots[i * 2] - wantX;
            float dy = slots[i * 2 + 1] - wantY;
            float distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                bestOrder = order;
            }
        }
        if (!bestOrder.equals(shown)) {
            shown.clear();
            shown.addAll(bestOrder);
        }
    }

    private void dropCard() {
        ModuleCard card = dragCard;
        dragCard = null;
        if (card == null) return;
        card.slotX.set(dragDrawX);
        card.slotY.set(dragDrawY);
        settleTime = 0;
        columns.clear();
        Page page = currentPage();
        if (page.category() != null) {
            List<String> names = new ArrayList<>();
            for (ModuleCard shownCard : shown) names.add(shownCard.module.name);
            GuiPrefs.setOrder(page.category().name(), names);
        }
    }

    private @Nullable ModuleCard scrollTo;

    private void openModule(Module target) {
        if (!hasCard(target) || !Ruhtles.MODULES.available(target)) return;
        ModuleCard card = cardFor(target);
        boolean pizza = module.mode.is("CherryPizza");
        for (int i = 0; i < pages.size(); i++) {
            Page p = pages.get(i);
            if (p.kind() == Kind.CATEGORY && pageModules(p.category(), pizza).contains(target)) {
                select(i);
                break;
            }
        }
        scrollTo = card;
    }

    private void select(int index) {
        if (index == page && search.isEmpty()) return;
        search = "";
        searchFocused = false;
        close();
        for (ModuleCard card : cards.values()) card.cancelInput();
        leaving.clear();
        leaving.addAll(shown);
        kept.clear();
        if (pages.get(index).kind() == Kind.RECENT) recentSnapshot = GuiPrefs.recent();
        if (pages.get(index).kind() == Kind.FAVORITES) favoritesSnapshot = GuiPrefs.favorites();
        dev.features.visuals.world.Sounds.ui(index > page ? dev.game.ClientSounds.Sound.CATEGORY : dev.game.ClientSounds.Sound.CATEGORY_BACK);
        previousPage = page;
        page = index;
        pageTime = 0;
        scrollTarget = 0;
        iconBounce.set(0);
        iconBounce.kick(10);
    }

    private Page currentPage() {
        return pages.get(page);
    }

    private float iconY(int index) {
        return iconTop + index * iconStep;
    }

    private float windowWidth() {
        return sidebarWidth + MAIN_WIDTH;
    }

    private void toggleSidebar() {
        GuiPrefs.setSidebarExpanded(!GuiPrefs.sidebarExpanded());
        iconBounce.kick(6);
    }

    private int slotOf(int pageIndex) {
        Kind kind = pages.get(pageIndex).kind();
        if (kind == Kind.SETTINGS) return -1;
        if (kind == Kind.RECENT) return slotOf(pageOf(Kind.FAVORITES));
        return sidebar.indexOf(pageIndex);
    }

    private int pageOf(Kind kind) {
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).kind() == kind) return i;
        }
        return 0;
    }

    private void selectSlot(int slot) {
        int index = sidebar.get(slot);
        Kind kind = pages.get(index).kind();
        if (kind == Kind.FAVORITES && currentPage().isList() && search.isEmpty()) {
            select(pageOf(currentPage().kind() == Kind.FAVORITES ? Kind.RECENT : Kind.FAVORITES));
            return;
        }
        select(index);
    }

    private float indicatorHalf() {
        return Math.min(18, iconStep / 2 - 2);
    }

    private float iconHalf() {
        return Math.min(20, iconStep / 2);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onRender(RenderOverlayEvent event) {
        Renderer2D r = event.renderer;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        justOpened = false;
        theme.update(module);

        float rate = theme.speed / 14;
        openTime += delta * rate;
        pageTime += delta * rate;
        titleTime += delta * rate;
        time += delta;
        String style = theme.openAnimation;
        boolean sakura = style.equals("Sakura");

        float closed = 0;
        if (closing) {
            closed = Math.min(1, closeProgress.get() + delta * rate * (sakura ? 2.2f : 4.2f));
            closeProgress.set(closed);
            if (closed >= 1 && (!sakura || effectPetals.edgeDone())) {
                closeRequested = true;
                return;
            }
        }

        float targetWidth = (GuiPrefs.sidebarExpanded() ? SIDEBAR_EXPANDED : SIDEBAR_COLLAPSED) + MAIN_WIDTH;
        float fit = Math.min((r.width() - 16) / targetWidth, (r.height() - 16) / WINDOW_HEIGHT);
        float scale = Math.min(theme.scale * 1.25f / Math.max(1, r.scale()), fit);
        float width = r.width() / scale;
        float height = r.height() / scale;
        if (Float.isNaN(windowX)) {
            windowX = (width - windowWidth()) / 2;
            windowY = (height - WINDOW_HEIGHT) / 2;
        }
        sidebarExpand.update(GuiPrefs.sidebarExpanded() ? 1 : 0, delta, theme.speed * 1.1f);
        float spring = Math.max(0, sidebarSpring.update(GuiPrefs.sidebarExpanded() ? 1 : 0, delta * theme.speed / 14, 230, 21));
        float nextWidth = SIDEBAR_COLLAPSED + (SIDEBAR_EXPANDED - SIDEBAR_COLLAPSED) * spring;
        updateLanguageSwitch(delta);
        windowX -= nextWidth - sidebarWidth;
        sidebarWidth = nextWidth;

        float closeEased = Animation.easeInOutCubic(closed);
        float shrink = 1 - 0.07f * closeEased;
        float centerX = (windowX + windowWidth() / 2) * scale;
        float centerY = (windowY + WINDOW_HEIGHT / 2) * scale;
        transform.identity().translate(centerX, centerY).scale(shrink).translate(-centerX, -centerY).scale(scale);
        transform.invert(inverse);
        inverse.transformPosition((float) event.mouseX, (float) event.mouseY, mouse);

        if (dragging) {
            float follow = 1 - (float) Math.exp(-delta * 22);
            windowX += (mouse.x - dragX - windowX) * follow;
            windowY += (mouse.y - dragY - windowY) * follow;
        }
        windowX = Math.clamp(windowX, -windowWidth() + 80, width - 80);
        windowY = Math.clamp(windowY, -20, height - 60);

        context.renderer = r;
        context.theme = theme;
        context.particles = particles;
        context.popovers = this;
        context.mouseX = mouse.x;
        context.mouseY = mouse.y;
        context.delta = delta;
        context.time = time;
        context.screenWidth = width;
        context.screenHeight = height;
        context.tooltipTitle = null;
        context.tooltipText = null;

        float shift = updateShift(width);
        float vshift = updateVerticalShift(height);
        shownShift = Math.max(Math.abs(shift), Math.abs(vshift));
        context.hoverAllowed = !closing && !dragging && !gesturing && Math.abs(shift) < 0.02f && Math.abs(vshift) < 0.02f;
        if (popover != null && popover.isOver(mouse.x, mouse.y)) context.hoverAllowed = false;
        if (scriptEditor.visible() && scriptEditor.covers(mouse.x, mouse.y)) context.hoverAllowed = false;

        float backdrop = Animation.easeOutCubic(openTime * 2.5f) * (1 - closeEased);
        renderBackdrop(r, backdrop, width, height, scale, delta);
        renderSnow(r, false, backdrop, width, height, scale, delta, (float) event.mouseX / scale, (float) event.mouseY / scale);

        float styleAlpha = 1;
        float offsetY = 0;
        float styleScale = 1;
        float wipeFrom = Float.NEGATIVE_INFINITY;
        float wipeTo = Float.POSITIVE_INFINITY;
        float sakuraShown = 1;
        switch (style) {
            case "Slide" -> {
                float in = Animation.easeOutCubic(Animation.clamp01(openTime / 0.5f));
                offsetY = (1 - in) * 26 + Animation.easeInOutCubic(closed) * 18;
                styleAlpha = Animation.easeOutCubic(Animation.clamp01(openTime / 0.3f));
            }
            case "Fade" -> {
                float in = Animation.clamp01(openTime / 0.42f);
                styleAlpha = Animation.easeInOutCubic(in);
                styleScale = 0.96f + 0.04f * Animation.easeOutCubic(in);
            }
            case "Sakura" -> {
                float open = Animation.easeInOutCubic(Animation.clamp01(openTime / 0.55f));
                float edgeX = windowX - 12 + (windowWidth() + 24) * (closing ? Animation.easeInOutCubic(closed) : open);
                boolean sweeping = closing ? closed < 1 : open < 1;
                sakuraShown = closing ? 1 - Animation.easeInOutCubic(closed) : open;
                if (sweeping) effectPetals.edge(edgeX, windowY + 4, WINDOW_HEIGHT - 8, delta * 150);
                if (closing) wipeFrom = edgeX;
                else if (sweeping) wipeTo = edgeX;
            }
            default -> {
            }
        }
        unrollTime = style.equals("Unroll") ? openTime : openTime + 1;
        glassFade = styleAlpha * (1 - closeEased);

        r.push();
        r.translate(centerX, centerY);
        r.scale(shrink, shrink);
        r.translate(-centerX, -centerY);
        r.scale(scale, scale);
        boolean wiping = wipeFrom != Float.NEGATIVE_INFINITY || wipeTo != Float.POSITIVE_INFINITY;
        r.pushAlpha(wiping ? 1 : 1 - closeEased);
        shadowElsewhere = wiping;
        if (wiping) {
            r.outerShadow(windowX, windowY + offsetY, windowWidth(), WINDOW_HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Color.multiplyAlpha(Theme.GLASS_SHADOW, sakuraShown));
            float clipFrom = Math.max(wipeFrom, -10000);
            float clipTo = Math.min(wipeTo, 10000);
            r.pushClip(clipFrom, -10000, Math.max(0, clipTo - clipFrom), 20000);
        }

        float overviewIn = Animation.easeInOutCubic(context.animate(overviewShown, overview ? 1 : 0, 1.1f));
        boolean cards = overviewIn > 0.001f;
        if (cards) renderOverview(r, width, height, overviewIn, closeEased, styleAlpha, delta);

        if (!cards && Math.abs(shift) < 0.999f && Math.abs(vshift) < 0.999f) {
            r.push();
            float leaveY = vshift > 0 ? -vshift * (windowY + WINDOW_HEIGHT + 40) : -vshift * (height - windowY + 40);
            float leaveX = shift > 0 ? shift * (width - windowX + 40) : shift * (windowX + windowWidth() + 40);
            r.translate(leaveX, offsetY + leaveY);
            if (styleScale != 1) {
                float pivotX = windowX + windowWidth() / 2;
                float pivotY = windowY + WINDOW_HEIGHT / 2;
                r.translate(pivotX, pivotY);
                r.scale(styleScale, styleScale);
                r.translate(-pivotX, -pivotY);
            }
            r.pushAlpha(styleAlpha);
            renderWindow(r, wiping ? 0 : closeEased);
            renderSnowCap(r, leaveX, offsetY + leaveY, styleAlpha * (1 - closeEased));
            r.popAlpha();
            r.pop();
        }

        if (!cards && shift > 0.001f) {
            musicTime += delta * rate;
            float musicX = windowX - (1 - shift) * (windowX + MusicPanel.WIDTH + 40);
            boolean allowed = context.hoverAllowed;
            context.hoverAllowed = !closing && !gesturing && !dragging && shift > 0.98f;
            r.push();
            r.translate(0, offsetY);
            if (styleScale != 1) {
                float pivotX = windowX + windowWidth() / 2;
                float pivotY = windowY + WINDOW_HEIGHT / 2;
                r.translate(pivotX, pivotY);
                r.scale(styleScale, styleScale);
                r.translate(-pivotX, -pivotY);
            }
            r.pushAlpha(styleAlpha);
            music.render(context, musicX, windowY, Animation.clamp01(musicTime * 1.4f), glassFade * Animation.clamp01(shift * 3));
            r.popAlpha();
            r.pop();
            context.hoverAllowed = allowed;
        } else {
            musicTime = 0;
        }

        if (!cards && shift < -0.001f) {
            recorderTime += delta * rate;
            float recorderX = windowX + (1 + shift) * (width - windowX + 40);
            boolean allowed = context.hoverAllowed;
            context.hoverAllowed = !closing && !gesturing && !dragging && shift < -0.98f;
            r.push();
            r.translate(0, offsetY);
            if (styleScale != 1) {
                float pivotX = windowX + windowWidth() / 2;
                float pivotY = windowY + WINDOW_HEIGHT / 2;
                r.translate(pivotX, pivotY);
                r.scale(styleScale, styleScale);
                r.translate(-pivotX, -pivotY);
            }
            r.pushAlpha(styleAlpha);
            recorder.render(context, recorderX, windowY, Animation.clamp01(recorderTime * 1.4f), glassFade * Animation.clamp01(-shift * 3));
            r.popAlpha();
            r.pop();
            context.hoverAllowed = allowed;
        } else {
            recorderTime = 0;
        }

        if (!cards && vshift > 0.001f) {
            browserTime += delta * rate;
            float browserY = windowY + (1 - vshift) * (height - windowY + 40);
            boolean allowed = context.hoverAllowed;
            context.hoverAllowed = !closing && !gesturing && !dragging && vshift > 0.98f;
            r.push();
            r.translate(0, offsetY);
            r.pushAlpha(styleAlpha);
            browser.render(context, windowX, browserY, Animation.clamp01(browserTime * 1.4f), glassFade * Animation.clamp01(vshift * 3));
            r.popAlpha();
            r.pop();
            context.hoverAllowed = allowed;
        } else {
            browserTime = 0;
        }
        if (!cards && vshift < -0.001f) {
            botsTime += delta * rate;
            float botsY = windowY - (1 + vshift) * (windowY + WINDOW_HEIGHT + 40);
            boolean allowed = context.hoverAllowed;
            context.hoverAllowed = !closing && !gesturing && !dragging && vshift < -0.98f;
            r.push();
            r.translate(0, offsetY);
            r.pushAlpha(styleAlpha);
            bots.render(context, windowX, botsY, Animation.clamp01(botsTime * 1.4f), glassFade * Animation.clamp01(-vshift * 3));
            r.popAlpha();
            r.pop();
            context.hoverAllowed = allowed;
        } else {
            botsTime = 0;
        }
        if (wiping) r.popClip();

        renderTutorial(r, width, height, styleAlpha * (1 - Animation.clamp01(Math.max(Math.abs(shift), Math.abs(vshift)))));
        renderGestureHints(r, width, height, shift, styleAlpha);

        context.hoverAllowed = !closing && popover == null;
        scriptEditor.notifier(this);
        if (scriptEditor.visible()) {
            context.tooltipTitle = null;
            context.tooltipText = null;
        }
        context.hoverAllowed = !closing;
        renderPopovers(r, delta);
        renderTooltip(r, width, height, delta);
        if (theme.particles) particles.render(r, delta);
        else particles.clear();

        r.popAlpha();
        r.pop();

        renderSnow(r, true, backdrop, width, height, scale, delta, 0, 0);

        if (!effectPetals.isEmpty()) {
            r.push();
            r.scale(scale, scale);
            effectPetals.render(r, delta, theme.accent, 1);
            r.pop();
        }
    }

    private void renderSnow(Renderer2D r, boolean front, float backdrop, float width, float height, float scale, float delta, float mouseX, float mouseY) {
        dev.features.visuals.newyear.NewYear newYear = dev.features.visuals.newyear.NewYear.get();
        dev.ui.kit.Snow snow = dev.features.visuals.newyear.NewYear.MENU;
        if (newYear == null || !newYear.menuSnow.isEnabled()) {
            if (!front) snow.clear();
            return;
        }
        if (!front) {
            newYear.configure(snow);
            snow.frame(width, height, delta, mouseX, mouseY, !closing, newYear.density.getFloat(), newYear.wind.getFloat(), !closing);
        }
        r.push();
        r.scale(scale, scale);
        if (front) snow.renderFront(r, backdrop);
        else snow.renderBack(r, backdrop);
        r.pop();
    }

    private void renderSnowCap(Renderer2D r, float offsetX, float offsetY, float alpha) {
        dev.features.visuals.newyear.NewYear newYear = dev.features.visuals.newyear.NewYear.get();
        if (newYear == null || !newYear.menuSnow.isEnabled() || !newYear.piles.isEnabled()) return;
        float reveal = Animation.easeOutCubic(Animation.stagger(unrollTime, 0.12f, 0.55f));
        float shown = alpha * reveal * reveal;
        dev.ui.kit.Snow.Cap cap = dev.features.visuals.newyear.NewYear.MENU.cap("window");
        cap.place(windowX, windowY, windowWidth(), RADIUS, offsetX, offsetY, 6.5f, shown);
        cap.render(r, time);
    }

    private void renderBackdrop(Renderer2D r, float backdrop, float width, float height, float scale, float delta) {
        switch (theme.background) {
            case "Blur" -> {
                float blur = theme.blurStrength * backdrop;
                if (blur > 0.05f) r.blur(0, 0, r.width(), r.height(), 0, blur);
                r.verticalGradient(0, 0, r.width(), r.height(), 0, Color.withAlpha(Color.BLACK, 0.25f * backdrop), Color.withAlpha(Color.BLACK, 0.6f * backdrop));
            }
            case "Dim" -> r.verticalGradient(0, 0, r.width(), r.height(), 0, Color.withAlpha(Color.BLACK, 0.42f * backdrop), Color.withAlpha(Color.BLACK, 0.72f * backdrop));
            case "Sakura" -> r.verticalGradient(0, 0, r.width(), r.height(), 0, Color.withAlpha(Color.BLACK, 0.3f * backdrop), Color.withAlpha(Color.BLACK, 0.62f * backdrop));
            default -> {
            }
        }

        if (!theme.background.equals("Sakura")) {
            backgroundPetals.clear();
            prewarmed = false;
            return;
        }
        if (!prewarmed) {
            prewarmed = true;
            backgroundPetals.prewarm(width, height, 26);
        }
        if (!closing) backgroundPetals.fall(width, height, delta, 7);
        r.push();
        r.scale(scale, scale);
        backgroundPetals.render(r, delta, theme.accent, backdrop);
        r.pop();
    }

    private float updateShift(float width) {
        if (gesturing) {
            decideAxis();
            if (gestureAxis != 1) return context.spring(musicShift, musicTarget, 170, 24);
            float dx = mouse.x - gestureStartX;
            float travel = Math.min(260, width * 0.35f);
            float low = gestureBase > 0.5f ? 0 : -1;
            float high = gestureBase < -0.5f ? 0 : 1;
            gestureValue = Math.clamp(gestureBase - dx / travel, low, high);
            musicShift.set(gestureValue);
            return gestureValue;
        }
        return context.spring(musicShift, musicTarget, 170, 24);
    }

    private float updateVerticalShift(float height) {
        if (gesturing && gestureAxis == 2) {
            float dy = mouse.y - gestureStartY;
            float travel = Math.min(220, height * 0.35f);
            float low = verticalBase > 0.5f ? 0 : -1;
            float high = verticalBase < -0.5f ? 0 : 1;
            verticalValue = Math.clamp(verticalBase - dy / travel, low, high);
            verticalShift.set(verticalValue);
            return verticalValue;
        }
        return context.spring(verticalShift, verticalTarget, 170, 24);
    }

    private void decideAxis() {
        if (gestureAxis != 0) return;
        float dx = mouse.x - gestureStartX;
        float dy = mouse.y - gestureStartY;
        if (Math.max(Math.abs(dx), Math.abs(dy)) < 8) return;
        if (musicTarget != 0) gestureAxis = 1;
        else if (verticalTarget != 0) gestureAxis = 2;
        else gestureAxis = Math.abs(dx) >= Math.abs(dy) ? 1 : 2;
    }

    private boolean inBrowser() {
        return verticalTarget > 0.5f;
    }

    private boolean inBots() {
        return verticalTarget < -0.5f;
    }

    private void setVertical(int target) {
        if (target == Math.round(verticalTarget)) return;
        dev.lib.Trace.log("gui", "page " + (target == 1 ? "browser" : target == -1 ? "bots" : "menu"));
        if (inBrowser()) browser.cancelInput();
        if (inBots()) bots.cancelInput();
        verticalTarget = target;
        if (target == 1) browser.popIcon();
        if (target == -1) bots.popIcon();
        if (target != 0) {
            close();
            searchFocused = false;
            dragging = false;
            for (ModuleCard card : cards.values()) card.cancelInput();
        }
    }

    private boolean inMusic() {
        return musicTarget > 0.5f;
    }

    private boolean inRecorder() {
        return musicTarget < -0.5f;
    }

    private void startGesture(float mx) {
        gesturing = true;
        gestureStartX = mx;
        gestureStartY = mouse.y;
        gestureAxis = 0;
        gestureBase = musicTarget;
        gestureValue = musicTarget;
        verticalBase = verticalTarget;
        verticalValue = verticalTarget;
        searchFocused = false;
    }

    private void endGesture() {
        gesturing = false;
        if (gestureAxis == 2) {
            int target;
            if (verticalBase > 0.5f) target = verticalValue > 0.78f ? 1 : 0;
            else if (verticalBase < -0.5f) target = verticalValue < -0.78f ? -1 : 0;
            else target = verticalValue > 0.22f ? 1 : verticalValue < -0.22f ? -1 : 0;
            setVertical(target);
            return;
        }
        if (gestureAxis == 0) return;
        int target;
        if (gestureBase > 0.5f) target = gestureValue > 0.78f ? 1 : 0;
        else if (gestureBase < -0.5f) target = gestureValue < -0.78f ? -1 : 0;
        else target = gestureValue > 0.22f ? 1 : gestureValue < -0.22f ? -1 : 0;
        setSide(target);
    }

    private void setMusic(boolean shown) {
        setSide(shown ? 1 : 0);
    }

    private void setSide(int target) {
        if (target == Math.round(musicTarget)) return;
        dev.lib.Trace.log("gui", "page " + (target == 1 ? "music" : target == -1 ? "recorder" : "menu"));
        if (inRecorder()) recorder.cancelInput();
        musicTarget = target;
        if (target == 1) music.popIcon();
        if (target == -1) recorder.popIcon();
        if (target != 0) {
            close();
            searchFocused = false;
            dragging = false;
            for (ModuleCard card : cards.values()) card.cancelInput();
        }
    }

    private int currentCard() {
        if (inMusic()) return CARD_MUSIC;
        if (inRecorder()) return CARD_RECORDER;
        if (inBrowser()) return CARD_BROWSER;
        if (inBots()) return CARD_BOTS;
        return CARD_MENU;
    }

    private void toggleOverview() {
        overview = !overview;
        gesturing = false;
        dragging = false;
        close();
        searchFocused = false;
        for (ModuleCard card : cards.values()) card.cancelInput();
        recorder.cancelInput();
        browser.cancelInput();
        bots.cancelInput();
    }

    private void moveWindow(int key) {
        int side = Math.round(musicTarget);
        int vertical = Math.round(verticalTarget);
        int x = -side, y = vertical;
        int dx = key == InputConstants.KEY_LEFT ? -1 : key == InputConstants.KEY_RIGHT ? 1 : 0;
        int dy = key == InputConstants.KEY_UP ? -1 : key == InputConstants.KEY_DOWN ? 1 : 0;
        int nx = x + dx, ny = y + dy;
        if (nx != 0 && ny != 0) {
            nx = dx;
            ny = dy;
        }
        if (Math.abs(nx) > 1 || Math.abs(ny) > 1) return;
        if (ny != vertical) setVertical(0);
        if (-nx != side) setSide(0);
        if (nx != 0) setSide(-nx);
        if (ny != 0) setVertical(ny);
    }

    private void openCard(int card) {
        int horizontal = card == CARD_MUSIC ? 1 : card == CARD_RECORDER ? -1 : 0;
        int vertical = card == CARD_BROWSER ? 1 : card == CARD_BOTS ? -1 : 0;
        musicTarget = horizontal;
        musicShift.set(horizontal);
        verticalTarget = vertical;
        verticalShift.set(vertical);
        if (card == CARD_MUSIC) music.popIcon();
        if (card == CARD_RECORDER) recorder.popIcon();
        if (card == CARD_BROWSER) browser.popIcon();
        if (card == CARD_BOTS) bots.popIcon();
        cardPops[card].kick(8);
        overview = false;
    }

    private void renderOverview(Renderer2D r, float width, float height, float in, float closeEased, float styleAlpha, float delta) {
        float menuWidth = windowWidth();
        float sideWidth = MusicPanel.WIDTH;
        float scale = Math.min(height * 0.27f / WINDOW_HEIGHT, width * 0.26f / Math.max(menuWidth, sideWidth));
        float centerX = width / 2;
        float centerY = height / 2;
        float stepX = Math.max(menuWidth, sideWidth) * scale + 26;
        float stepY = WINDOW_HEIGHT * scale + 34;
        float[][] grid = {
            { centerX, centerY }, { centerX - stepX, centerY }, { centerX + stepX, centerY },
            { centerX, centerY - stepY }, { centerX, centerY + stepY },
        };
        float homeX = windowX + menuWidth / 2;
        float homeY = windowY + WINDOW_HEIGHT / 2;
        int current = currentCard();
        float[][] away = {
            { 0, 0 }, { -(width + 200), 0 }, { width + 200, 0 }, { 0, -(height + 200) }, { 0, height + 200 },
        };

        r.rect(0, 0, width, height, 0, Color.withAlpha(Color.BLACK, 0.35f * in));
        boolean allowed = context.hoverAllowed;
        int hovered = -1;
        for (int card = 0; card < 5; card++) {
            float fromX = homeX + (card == current ? 0 : away[card][0] - away[current][0]);
            float fromY = homeY + (card == current ? 0 : away[card][1] - away[current][1]);
            float cx = fromX + (grid[card][0] - fromX) * in;
            float cy = fromY + (grid[card][1] - fromY) * in;
            float cardScale = 1 + (scale - 1) * in;
            float halfWidth = (card == CARD_MENU ? menuWidth : sideWidth) * cardScale / 2;
            float halfHeight = WINDOW_HEIGHT * cardScale / 2;
            cardRects[card] = new float[] { cx, cy, halfWidth, halfHeight };
            boolean over = overview && in > 0.95f && Math.abs(mouse.x - cx) < halfWidth && Math.abs(mouse.y - cy) < halfHeight;
            if (over) hovered = card;
            float hover = context.animate(cardHovers[card], over ? 1 : 0, 1.4f);
            float pop = context.spring(cardPops[card], 0, 420, 13);
            float lift = 1 + 0.05f * hover * in + pop * 0.02f;
            float alpha = card == current ? 1 : Animation.clamp01(in * 1.3f);
            if (alpha <= 0.01f) continue;

            if (hover > 0.01f) r.shadow(cx - halfWidth * lift, cy - halfHeight * lift, halfWidth * 2 * lift, halfHeight * 2 * lift, 15 * cardScale * lift, 22, Color.multiplyAlpha(theme.accent, 0.35f * hover));
            r.push();
            r.translate(cx, cy);
            r.scale(cardScale * lift, cardScale * lift);
            context.hoverAllowed = false;
            r.pushAlpha(alpha * styleAlpha);
            switch (card) {
                case CARD_MENU -> {
                    r.translate(-homeX, -homeY);
                    renderWindow(r, closeEased);
                }
                case CARD_MUSIC -> {
                    r.translate(-(windowX + sideWidth / 2), -homeY);
                    music.render(context, windowX, windowY, 1, 0);
                }
                case CARD_RECORDER -> {
                    r.translate(-(windowX + sideWidth / 2), -homeY);
                    recorder.render(context, windowX, windowY, 1, 0);
                }
                case CARD_BOTS -> {
                    r.translate(-(windowX + sideWidth / 2), -homeY);
                    bots.render(context, windowX, windowY, 1, 0);
                }
                default -> {
                    r.translate(-(windowX + sideWidth / 2), -homeY);
                    browser.renderPreview(context, windowX, windowY);
                }
            }
            r.popAlpha();
            r.pop();

            float labelIn = Animation.clamp01(in * 1.5f - 0.5f);
            if (labelIn > 0.01f) {
                String name = Lang.tr(CARD_NAMES[card]);
                float size = 10;
                r.pushAlpha(labelIn * styleAlpha);
                r.text(Theme.MEDIUM, name, cx - Theme.MEDIUM.width(name, size) / 2, Theme.textY(Theme.MEDIUM, size, cy + halfHeight * lift + 11), size,
                    Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(hover, card == current ? 0.6f : 0)));
                r.popAlpha();
            }
        }
        context.hoverAllowed = allowed;
        if (hovered >= 0) context.tooltip(Lang.tr(CARD_NAMES[hovered]), Lang.tr("Click to open, Ctrl Alt or Esc to go back"));
    }

    private float[] tutorialTarget(int step) {
        float mainX = windowX + sidebarWidth;
        ModuleCard card = null;
        for (ModuleCard candidate : shown) {
            if (candidate.y() >= windowY + CONTENT_TOP - 2 && candidate.y() + ModuleCard.HEADER_HEIGHT < windowY + WINDOW_HEIGHT) {
                card = candidate;
                break;
            }
        }
        float[] content = { mainX + CONTENT_X, windowY + CONTENT_TOP, MAIN_WIDTH - CONTENT_X * 2, 60 };
        return switch (step) {
            case 0 -> new float[] { windowX + 8, windowY + iconY(0) - iconHalf() - 4, sidebarWidth - 16, iconY(sidebar.size() - 1) - iconY(0) + iconHalf() * 2 + 8 };
            case 1 -> new float[] { mainX + SEARCH_X - FILTER_GAP - SEARCH_HEIGHT, windowY + SEARCH_Y, SEARCH_WIDTH + FILTER_GAP + SEARCH_HEIGHT, SEARCH_HEIGHT };
            case 2 -> card != null ? new float[] { card.x(), card.y(), card.width(), ModuleCard.HEADER_HEIGHT } : content;
            default -> card != null ? card.chipBounds() : content;
        };
    }

    private void finishTutorial() {
        tutorialStep = -1;
        tutorialPending = false;
        GuiPrefs.finishTutorial();
    }

    private void nextTutorialStep() {
        tutorialStep++;
        if (tutorialStep >= TUTORIAL.length) {
            finishTutorial();
            return;
        }
        tutorialShownStep = tutorialStep;
        tutorialPop.kick(6);
    }

    private static List<String> wrap(String text, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String tried = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && Theme.REGULAR.width(tried, Theme.DESCRIPTION_SIZE) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(tried);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    private static boolean inside(float[] box, float x, float y) {
        return x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }

    private void renderTutorial(Renderer2D r, float width, float height, float alpha) {
        if (tutorialPending && tutorialStep < 0 && openTime > 1.05f && !closing && popover == null && !inMusic() && !gesturing) {
            tutorialStep = 0;
            tutorialShownStep = 0;
            tutorialPlaced = false;
        }
        float shown = context.animate(tutorialAlpha, tutorialStep >= 0 ? 1 : 0, 0.8f) * alpha;
        if (shown <= 0.01f) return;

        float[] target = tutorialTarget(tutorialShownStep);
        if (!tutorialPlaced) {
            tutorialPlaced = true;
            ringX.set(target[0]);
            ringY.set(target[1]);
            ringWidth.set(target[2]);
            ringHeight.set(target[3]);
        }
        float tx = context.animate(ringX, target[0], 0.7f);
        float ty = context.animate(ringY, target[1], 0.7f);
        float tw = context.animate(ringWidth, target[2], 0.7f);
        float th = context.animate(ringHeight, target[3], 0.7f);
        Theme theme = context.theme;

        r.pushAlpha(shown);
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 3.2f);
        float pad = 4 + pulse * 1.5f;
        float ringRadius = Math.min(th / 2 + pad, 14);
        r.outline(tx - pad, ty - pad, tw + pad * 2, th + pad * 2, ringRadius, 1.2f, Color.multiplyAlpha(theme.accent, 0.45f + 0.3f * pulse));

        String[] step = TUTORIAL[tutorialShownStep];
        float boxWidth = 214;
        List<String> lines = wrap(Lang.tr(step[1]), boxWidth - 24);
        float boxHeight = 36 + lines.size() * 13 + 34;
        float boxX;
        float boxY;
        if (tutorialShownStep == 0) {
            boxX = tx + tw + 16;
            boxY = ty + 6;
        } else {
            boxX = tx + tw / 2 - boxWidth / 2;
            boxY = ty + th + 14;
            if (boxY + boxHeight > height - 8) boxY = ty - boxHeight - 14;
        }
        boxX = Math.clamp(boxX, 8, Math.max(8, width - boxWidth - 8));
        boxY = Math.clamp(boxY, 8, Math.max(8, height - boxHeight - 8));
        bubble[0] = boxX;
        bubble[1] = boxY;
        bubble[2] = boxWidth;
        bubble[3] = boxHeight;

        float pop = context.spring(tutorialPop, 0, 400, 14);
        r.push();
        float popScale = 1 + pop * 0.02f;
        r.translate(boxX + boxWidth / 2, boxY + boxHeight / 2);
        r.scale(popScale, popScale);
        r.translate(-(boxX + boxWidth / 2), -(boxY + boxHeight / 2));
        r.shadow(boxX, boxY + 3, boxWidth, boxHeight, 10, 14, 0x99000000);
        r.rect(boxX, boxY, boxWidth, boxHeight, 10, Theme.POPOVER);
        r.outline(boxX, boxY, boxWidth, boxHeight, 10, 1, Theme.FIELD_BORDER);

        r.text(Theme.MEDIUM, Lang.tr(step[0]), boxX + 12, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, boxY + 18), Theme.LABEL_SIZE, Theme.TEXT);
        for (int i = 0; i < lines.size(); i++) {
            r.text(Theme.REGULAR, lines.get(i), boxX + 12, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, boxY + 34 + i * 13), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }

        float footerY = boxY + boxHeight - 18;
        String counter = (tutorialShownStep + 1) + " / " + TUTORIAL.length;
        r.text(Theme.MEDIUM, counter, boxX + 12, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, footerY), Theme.HINT_SIZE, Theme.MUTED);

        String next = Lang.tr(tutorialShownStep == TUTORIAL.length - 1 ? "Done" : "Next");
        float nextWidth = Theme.MEDIUM.width(next, Theme.HINT_SIZE) + 20;
        float nextX = boxX + boxWidth - 12 - nextWidth;
        nextButton[0] = nextX;
        nextButton[1] = footerY - 10;
        nextButton[2] = nextWidth;
        nextButton[3] = 20;
        float nextHover = context.animate(tutorialNextHover, inside(nextButton, mouse.x, mouse.y) ? 1 : 0, 1.4f);
        r.rect(nextX, footerY - 10, nextWidth, 20, 10, Color.multiplyAlpha(theme.accent, 0.85f + 0.15f * nextHover));
        r.text(Theme.MEDIUM, next, nextX + 10, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, footerY), Theme.HINT_SIZE, theme.onAccent());

        if (tutorialShownStep < TUTORIAL.length - 1) {
            String skip = Lang.tr("Skip");
            float skipWidth = Theme.MEDIUM.width(skip, Theme.HINT_SIZE) + 12;
            float skipX = nextX - 6 - skipWidth;
            skipButton[0] = skipX;
            skipButton[1] = footerY - 10;
            skipButton[2] = skipWidth;
            skipButton[3] = 20;
            float skipHover = context.animate(tutorialSkipHover, inside(skipButton, mouse.x, mouse.y) ? 1 : 0, 1.4f);
            r.text(Theme.MEDIUM, skip, skipX + 6, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, footerY), Theme.HINT_SIZE, Color.lerp(Theme.MUTED, Theme.TEXT, skipHover));
        } else {
            skipButton[2] = 0;
        }
        r.pop();
        r.popAlpha();
    }

    private boolean tutorialClicked(float mx, float my) {
        if (tutorialStep < 0) return false;
        if (inside(nextButton, mx, my)) {
            nextTutorialStep();
            return true;
        }
        if (skipButton[2] > 0 && inside(skipButton, mx, my)) {
            finishTutorial();
            return true;
        }
        return inside(bubble, mx, my);
    }

    private void renderGestureHints(Renderer2D r, float width, float height, float shift, float alpha) {
        boolean calm = !closing && !gesturing && popover == null && tutorialStep < 0 && !tutorialPending;
        if (gestureHintsSeen < 2 && calm && Math.abs(shift) < 0.02f && Math.abs(verticalShift.get()) < 0.02f && !inMusic() && !inRecorder() && !inBrowser() && !inBots() && openTime > 1.1f) gestureHintClock += context.delta;
        boolean showGesture = gestureHintsSeen < 2 && gestureHintClock > 0.3f && gestureHintClock < 6.5f && calm && shift < 0.02f;
        if (showGesture && !gestureHintCounted) {
            gestureHintCounted = true;
            GuiPrefs.gestureHintShown();
        }
        float gesture = context.animate(gestureHint, showGesture ? 1 : 0, 0.7f);
        if (gesture > 0.01f) {
            float y = Math.min(windowY + WINDOW_HEIGHT + 12, height - 34);
            drawHint(r, Lang.tr("Hold the left button outside the menu: left music, right recorder, up browser, down bots"), windowX + windowWidth() / 2, y, gesture * alpha, true);
        }

        if (musicHintsSeen < 2 && !closing && !gesturing && shift > 0.98f) musicHintClock += context.delta;
        boolean showMusic = musicHintsSeen < 2 && musicHintClock > 0.5f && musicHintClock < 5.5f && !gesturing && shift > 0.98f && !closing;
        if (showMusic && !musicHintCounted) {
            musicHintCounted = true;
            GuiPrefs.musicHintShown();
        }
        float back = context.animate(musicHint, showMusic ? 1 : 0, 0.7f);
        if (back > 0.01f) {
            float y = Math.min(music.y() + MusicPanel.HEIGHT + 12, height - 34);
            drawHint(r, Lang.tr("Swipe right outside the window to get back to the modules"), music.x() + MusicPanel.WIDTH / 2, y, back * alpha, false);
        }
    }

    private void drawHint(Renderer2D r, String text, float centerX, float y, float alpha, boolean left) {
        float textWidth = Theme.REGULAR.width(text, Theme.DESCRIPTION_SIZE);
        float boxWidth = textWidth + 44;
        float boxHeight = 26;
        float boxX = centerX - boxWidth / 2;
        float boxY = y + (1 - Animation.easeOutBack(alpha)) * 8;
        r.pushAlpha(alpha);
        r.shadow(boxX, boxY + 3, boxWidth, boxHeight, boxHeight / 2, 12, 0x88000000);
        r.rect(boxX, boxY, boxWidth, boxHeight, boxHeight / 2, Theme.POPOVER);
        r.outline(boxX, boxY, boxWidth, boxHeight, boxHeight / 2, 1, Theme.FIELD_BORDER);
        float direction = left ? -1 : 1;
        float nudge = (float) Math.max(0, Math.sin(time * 4)) * 2.5f * direction;
        float arrowX = boxX + 18 + nudge;
        float arrowY = boxY + boxHeight / 2;
        int color = Color.multiplyAlpha(context.theme.accent, 0.9f);
        Icons.arrow(r, arrowX, arrowY, 9, left, color);
        r.text(Theme.REGULAR, text, boxX + 32, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, arrowY), Theme.DESCRIPTION_SIZE, Theme.LABEL);
        r.popAlpha();
    }

    private void renderWindow(Renderer2D r, float closeEased) {
        float x = windowX;
        float y = windowY;

        float sidebarIn = Animation.easeOutBack(Animation.stagger(unrollTime, 0, 0.45f));
        float reveal = Animation.easeOutCubic(Animation.stagger(unrollTime, 0.12f, 0.55f)) * (1 - closeEased * 0.92f);
        float mainWidth = MAIN_WIDTH * reveal;

        float shadowAlpha = Animation.clamp01(unrollTime * 2.5f) * (1 - closeEased);
        if (!shadowElsewhere) r.outerShadow(x, y, sidebarWidth + mainWidth, WINDOW_HEIGHT, RADIUS, Theme.GLASS_SHADOW_SIZE, Color.multiplyAlpha(Theme.GLASS_SHADOW, shadowAlpha));

        float sidebarSlide = (1 - sidebarIn) * -24;
        if (theme.glass) {
            r.push();
            r.translate(sidebarSlide, 0);
            float glass = Theme.GLASS_BLUR * glassFade * Animation.clamp01(unrollTime * 3.5f);
            if (glass > 0.05f) r.blur(x, y, sidebarWidth + Math.min(RADIUS, mainWidth), WINDOW_HEIGHT, RADIUS, glass);
            r.pop();
        }

        if (mainWidth > 1) {
            float mainX = x + sidebarWidth;
            float vertical = 0.96f + 0.04f * reveal;
            float mainHeight = WINDOW_HEIGHT * vertical;
            float mainY = y + (WINDOW_HEIGHT - mainHeight) / 2;
            r.rect(mainX - 1, mainY, mainWidth + 1, mainHeight, 0, RADIUS, RADIUS, 0, Color.BLACK);
            pageTint(r, mainX - 1, mainY, mainWidth + 1, mainHeight);

            r.pushClip(mainX, y, mainWidth, WINDOW_HEIGHT, 0, RADIUS, RADIUS, 0);
            renderAmbient(r, mainX, y);
            float dip = languageDip();
            r.push();
            r.translate(0, dip * 5);
            r.pushAlpha(languageAlpha());
            renderPage(r, mainX, y);
            r.popAlpha();
            r.pop();
            boolean pageHover = context.hoverAllowed;
            context.hoverAllowed = !closing && popover == null;
            scriptEditor.notifier(this);
            scriptEditor.consoleToggle(scriptConsole::toggle);
            scriptEditor.render(context, mainX, y, MAIN_WIDTH, WINDOW_HEIGHT);
            if (scriptEditor.visible()) renderNotice(r, mainX, y);
            r.popClip();
            scriptConsole.notifier(this);
            scriptConsole.selectedScript(scriptEditor::script);
            scriptConsole.render(context, mainX + MAIN_WIDTH, y, WINDOW_HEIGHT);
            context.hoverAllowed = pageHover;
        }

        r.push();
        r.translate(sidebarSlide, 0);
        r.pushAlpha(Animation.clamp01(unrollTime * 3.5f));
        int sidebar = theme.glass ? Theme.GLASS : 0xFF0B0B0D;
        r.rect(x, y, sidebarWidth, WINDOW_HEIGHT, RADIUS, 0, 0, RADIUS, sidebar);
        if (mainWidth <= 1) r.rect(x + sidebarWidth - RADIUS, y, RADIUS, WINDOW_HEIGHT, 0, RADIUS, RADIUS, 0, sidebar);
        renderSidebar(r, x, y);
        renderSidebarHandle(r, x, y);
        r.popAlpha();
        r.pop();
        renderLanguageSweep(r, x, y);
    }

    private final Animation handleHover = new Animation(0);
    private final Spring handlePop = new Spring(0);

    private float[] handleCenter() {
        return new float[] { windowX + sidebarWidth, windowY + HANDLE_Y };
    }

    private static final float HANDLE_Y = 33;
    private static final float HANDLE_RADIUS = 9;

    private void renderSidebarHandle(Renderer2D r, float x, float y) {
        float cx = x + sidebarWidth;
        float cy = y + HANDLE_Y;
        boolean over = context.isHovered(cx - HANDLE_RADIUS - 2, cy - HANDLE_RADIUS - 2, HANDLE_RADIUS * 2 + 4, HANDLE_RADIUS * 2 + 4);
        if (over) {
            context.tooltip(Lang.tr(GuiPrefs.sidebarExpanded() ? "Collapse sidebar" : "Expand sidebar"),
                Lang.tr("Shows the names of the pages next to the icons, Ctrl B"));
        }
        float hover = context.animate(handleHover, over ? 1 : 0, 1.3f);
        float pop = context.spring(handlePop, 0, 420, 12);
        float open = Animation.easeInOutCubic(sidebarExpand.get());
        float shown = Math.max(sidebarHover.get(), hover);
        float ripple = context.animate(handleRipple, 0, 0.9f);
        if (shown <= 0.01f && ripple <= 0.01f) return;
        float radius = (HANDLE_RADIUS - 1.5f) * (1 + hover * 0.1f + pop * 0.06f);
        if (ripple > 0.01f) r.circleOutline(cx, cy, radius + (1 - ripple) * 12, 1, Color.multiplyAlpha(theme.accent, 0.7f * ripple));
        r.pushAlpha(shown);
        r.circle(cx, cy, radius, Color.lerp(0xFF0B0B0D, 0xFF18181B, hover));
        r.push();
        r.rotate(-90 + 180 * open, cx, cy);
        Icons.chevron(r, cx, cy, 6, 0, Color.lerp(Theme.MUTED, Theme.TEXT, hover));
        r.pop();
        r.popAlpha();
    }

    private void renderAmbient(Renderer2D r, float mainX, float y) {
        if (closing || !theme.particles) return;
        sparkleTimer -= context.delta;
        if (sparkleTimer <= 0) {
            sparkleTimer = 0.35f + ThreadLocalRandom.current().nextFloat() * 0.5f;
            float sx = mainX + 20 + ThreadLocalRandom.current().nextFloat() * (MAIN_WIDTH - 40);
            float sy = y + WINDOW_HEIGHT * (0.45f + ThreadLocalRandom.current().nextFloat() * 0.5f);
            particles.drift(sx, sy, Color.multiplyAlpha(theme.accent, 0.35f));
        }
    }

    private void renderSidebar(Renderer2D r, float x, float y) {
        float logoIn = Animation.easeOutElastic(Animation.stagger(openTime, 0.1f, 0.9f));
        r.push();
        float logoCenterX = x + 22 + 10;
        float logoCenterY = y + 24 + 9;
        r.translate(logoCenterX, logoCenterY);
        r.scale(logoIn, logoIn);
        r.rotate((1 - logoIn) * -40, 0, 0);
        r.translate(-logoCenterX, -logoCenterY);
        if (Theme.russia()) Theme.flag(r, logoCenterX - 11, logoCenterY - 10, 22, 20, c -> Icons.logo(r, logoCenterX, logoCenterY, 20, c));
        else Icons.logo(r, logoCenterX, logoCenterY, 20, Color.WHITE);
        if (dev.features.visuals.newyear.NewYear.hatsOn()) logoHat.draw(r, logoCenterX + 2.5f, logoCenterY - 5.5f, 15, 14, context.delta, 1);
        r.pop();

        float open = Animation.easeInOutCubic(sidebarExpand.get());
        boolean overSidebar = context.isHovered(x, y, sidebarWidth, WINDOW_HEIGHT);
        float sideHover = context.animate(sidebarHover, overSidebar ? 1 : 0, 1.2f);
        boolean overLogo = context.isHovered(x + 10, y + 12, sidebarWidth - 20, 42);
        float logoGlow = context.animate(logoHover, overLogo ? 1 : 0, 1.3f);
        if (overLogo) {
            context.tooltip(Lang.tr(GuiPrefs.sidebarExpanded() ? "Collapse sidebar" : "Expand sidebar"),
                Lang.tr("Shows the names of the pages next to the icons, Ctrl B"));
        }
        r.pushClip(x, y, sidebarWidth, WINDOW_HEIGHT, RADIUS, 0, 0, RADIUS);
        if (open > 0.01f) {
            String word = "Ruhtles";
            float letterX = x + 50 - (1 - open) * 6;
            for (int k = 0; k < word.length(); k++) {
                String letter = word.substring(k, k + 1);
                float t = Animation.clamp01(open * 1.8f - k * 0.1f);
                float rise = (1 - Animation.easeOutBack(t)) * 7;
                r.pushAlpha(t * Animation.clamp01(logoIn));
                float letterY = Theme.textY(Theme.BOLD, 13.5f, logoCenterY + rise);
                if (Theme.russia()) {
                    float lx = letterX;
                    Theme.flag(r, lx - 1, logoCenterY + rise - 7, Theme.BOLD.width(letter, 13.5f) + 2, 14, c -> r.text(Theme.BOLD, letter, lx, letterY, 13.5f, c));
                } else {
                    r.text(Theme.BOLD, letter, letterX, letterY, 13.5f, Theme.TEXT);
                }
                r.popAlpha();
                letterX += Theme.BOLD.width(letter, 13.5f);
            }
        }
        r.popClip();

        int active = !searchingModules() ? slotOf(page) : -1;
        float targetCenter = iconY(Math.max(active, 0));
        boolean down = targetCenter > (indicatorTop.get() + indicatorBottom.get()) / 2;
        float half = indicatorHalf();
        context.spring(indicatorTop, targetCenter - half, down ? 90 : 320, down ? 16 : 26);
        context.spring(indicatorBottom, targetCenter + half, down ? 320 : 90, down ? 26 : 16);
        if (Math.abs(indicatorTop.get() - (targetCenter - half)) > 200) {
            indicatorTop.set(targetCenter - half);
            indicatorBottom.set(targetCenter + half);
        }
        float topEdge = y + indicatorTop.get();
        float bottomEdge = y + indicatorBottom.get();
        boolean onSettings = !searchingModules() && currentPage().isSettings();
        float indicatorAlpha = onSettings ? 0 : active >= 0 ? 1 : 0.25f;
        float blobHeight = Math.max(bottomEdge - topEdge, 20);
        float squeeze = Math.clamp((blobHeight - half * 2) / 60, 0, 0.35f);
        float blobWidth = 36 * (1 - squeeze * (1 - open));
        float blobLeft = lerp(x + ICON_X - blobWidth / 2, x + 9, open);
        float blobRight = lerp(x + ICON_X + blobWidth / 2, x + sidebarWidth - 9, open);
        if (indicatorAlpha > 0) {
            r.rect(blobLeft, topEdge, blobRight - blobLeft, blobHeight, Math.min(11, blobWidth / 2), Color.multiplyAlpha(0x14FFFFFF, indicatorAlpha));
        }

        float bounce = context.spring(iconBounce, 0, 420, 14);
        for (int i = 1; i < sidebar.size(); i++) {
            if (pages.get(sidebar.get(i)).kind() != Kind.FAVORITES || pages.get(sidebar.get(i - 1)).kind() != Kind.CATEGORY) continue;
            float dividerY = y + (iconY(i - 1) + iconY(i)) / 2;
            float shown = Animation.clamp01(Animation.stagger(openTime, 0.2f + i * 0.06f, 0.4f));
            float dividerLeft = lerp(x + ICON_X - 8, x + 16, open);
            float dividerRight = lerp(x + ICON_X + 8, x + sidebarWidth - 16, open);
            float dividerWidth = (dividerRight - dividerLeft) * shown;
            r.rect((dividerLeft + dividerRight) / 2 - dividerWidth / 2, dividerY - 0.5f, dividerWidth, 1, 0.5f, Color.multiplyAlpha(0x1AFFFFFF, shown));
        }
        float flip = context.animate(listFlip, currentPage().kind() == Kind.RECENT && !searchingModules() ? 1 : 0, 1.1f);
        for (int i = 0; i < sidebar.size(); i++) {
            Page p = pages.get(sidebar.get(i));
            float iconCenterY = y + iconY(i);
            float iconCenterX = x + ICON_X;
            float entered = Animation.easeOutBack(Animation.stagger(openTime, 0.18f + i * 0.06f, 0.5f));
            boolean hovered = context.isHovered(x + 8, iconCenterY - iconHalf(), sidebarWidth - 16, iconHalf() * 2);
            float hover = context.animate(iconHovers.get(i), hovered ? 1 : 0, 1.3f);
            float rowHover = context.animate(rowHovers.get(i), hovered && i != active ? 1 : 0, 1.4f);
            if (rowHover > 0.01f && open > 0.01f) {
                r.rect(x + 9, iconCenterY - indicatorHalf(), sidebarWidth - 18, indicatorHalf() * 2, 11, Color.multiplyAlpha(0x0AFFFFFF, rowHover * open));
            }
            float rowOpen = Animation.clamp01((open - i * 0.045f) / Math.max(0.2f, 1 - (sidebar.size() - 1) * 0.045f));
            if (rowOpen > 0.01f) renderRowLabel(r, p, i, x, iconCenterY, rowOpen, i == active, hover, entered, flip);
            if (hovered && open < 0.5f) {
                if (p.kind() == Kind.FAVORITES) {
                    context.tooltip(Lang.tr("Favorites and recent") + "  ·  " + (i + 1), Lang.format("Starred modules and the last %d you used, click again to switch", GuiPrefs.RECENT_SIZE));
                } else {
                    context.tooltip(Lang.tr(p.title()) + "  ·  " + (i + 1), p.kind() == Kind.COSMETICS ? Lang.tr("Capes, wings, pets and hats")
                        : p.kind() == Kind.SKINS ? Lang.tr("Weapon skins, only you see them")
                        : p.category() == null ? Lang.tr(p.title())
                        : Lang.format("%d modules", Ruhtles.MODULES.get(p.category()).size()));
                }
            }

            boolean selected = i == active;
            float alpha = selected ? 1 : 0.42f + 0.45f * hover;
            float size = ICON_SIZE * (1 + hover * 0.1f + (selected ? bounce * 0.05f : 0)) * entered;
            if (size <= 0.01f) continue;

            r.push();
            r.translate((1 - entered) * -10, 0);
            if (selected) r.rotate(bounce * 2.5f, iconCenterX, iconCenterY);
            int color = Theme.icon(Color.withAlpha(Color.WHITE, alpha * Animation.clamp01(entered)));
            if (p.kind() == Kind.FAVORITES) {
                float starSize = size * (1 - Animation.easeInOutCubic(Animation.clamp01(flip * 2)));
                float clockSize = size * Animation.easeOutBack(Animation.clamp01(flip * 2 - 1));
                float spinAngle = flip * 360;
                if (starSize > 0.05f) {
                    r.push();
                    r.rotate(spinAngle, iconCenterX, iconCenterY);
                    r.icon(IconFont.BOLD_STAR_FILLED, iconCenterX, iconCenterY, starSize, color);
                    r.pop();
                }
                if (clockSize > 0.05f) {
                    r.push();
                    r.rotate(spinAngle - 360, iconCenterX, iconCenterY);
                    r.icon(IconFont.BOLD_CLOCK, iconCenterX, iconCenterY, clockSize, color);
                    r.pop();
                }
            } else {
                Icon icon = p.kind() == Kind.COSMETICS ? IconFont.FILL_SHIRT : p.kind() == Kind.SCRIPTS ? IconFont.FILL_FOLDER : p.kind() == Kind.SKINS ? IconFont.LUM_TARGET : Icons.category(p.category());
                r.icon(icon, iconCenterX, iconCenterY, size, color);
            }
            r.pop();
        }

        float avatarIn = Animation.easeOutBack(Animation.stagger(openTime, 0.35f, 0.6f));
        float avatarX = x + ICON_X;
        float avatarY = y + AVATAR_Y;
        boolean overAvatar = open > 0.5f ? context.isHovered(x + 8, avatarY - AVATAR_RADIUS - 4, sidebarWidth - 16, AVATAR_RADIUS * 2 + 8)
            : context.isHovered(avatarX - AVATAR_RADIUS, avatarY - AVATAR_RADIUS, AVATAR_RADIUS * 2, AVATAR_RADIUS * 2);
        float hover = context.animate(avatarHover, overAvatar ? 1 : 0, 1.2f);
        float spin = context.spring(avatarSpin, 0, 160, 9);
        float picked = context.animate(avatarSelected, onSettings ? 1 : 0, 1.1f);
        if (overAvatar && open < 0.5f) context.tooltip(Lang.tr("Settings"), Lang.tr("Configs and profile"));
        if (open > 0.01f) {
            r.pushClip(x, y, sidebarWidth, WINDOW_HEIGHT, RADIUS, 0, 0, RADIUS);
            r.pushAlpha(open * avatarIn);
            float tx = x + LABEL_X - (1 - open) * 10;
            String name = Theme.MEDIUM.trim(dev.features.misc.StreamerMode.self(Profile.get().name()), 10.5f, sidebarWidth - LABEL_X - 12);
            r.text(Theme.MEDIUM, name, tx, Theme.textY(Theme.MEDIUM, 10.5f, avatarY - 5.5f), 10.5f, Theme.TEXT);
            r.text(Theme.REGULAR, Lang.tr("Settings"), tx, Theme.textY(Theme.REGULAR, 9, avatarY + 6.5f), 9,
                Color.lerp(Theme.MUTED, theme.accent, Math.max(picked, hover * 0.6f)));
            r.popAlpha();
            r.popClip();
        }
        float radius = AVATAR_RADIUS * avatarIn * (1 + hover * 0.06f);
        if (radius > 0.1f) {
            if (hover > 0.01f) {
                for (int i = 0; i < 12; i++) {
                    float start = i * 30 + time * 60;
                    Icons.arc(r, avatarX, avatarY, radius + 3.5f, start, start + 14, 1, Color.multiplyAlpha(0x88FFFFFF, hover));
                }
            }
            r.push();
            r.rotate(spin * 25, avatarX, avatarY);
            r.texture(Profile.get().avatar(), avatarX - radius, avatarY - radius, radius * 2, radius * 2, radius, Color.WHITE);
            if (dev.features.visuals.newyear.NewYear.hatsOn()) avatarHat.draw(r, avatarX - radius * 0.3f, avatarY - radius * 0.55f, radius * 1.3f, -24, context.delta, 1);
            r.pop();
            r.circleOutline(avatarX, avatarY, radius, 1, 0x1FFFFFFF);
            if (picked > 0.01f) {
                r.circle(avatarX, avatarY, radius + 5 * picked, Color.multiplyAlpha(theme.accent, 0.10f * picked));
                r.circleOutline(avatarX, avatarY, radius + 2.5f * picked, 1.4f, Color.multiplyAlpha(theme.accent, picked));
            }
            float badge = Math.max(hover, picked) * avatarIn * (1 - open);
            if (badge > 0.01f) {
                float bx = avatarX + radius * 0.72f;
                float by = avatarY + radius * 0.72f;
                float br = 6.5f * Animation.easeOutBack(Animation.clamp01(badge));
                r.circle(bx, by, br + 1.2f, 0xFF0B0B0D);
                r.circle(bx, by, br, Color.lerp(0xFF1E1E22, theme.accent, picked));
                r.push();
                r.rotate(time * 90 * hover, bx, by);
                r.icon(Icons.SETTINGS, bx, by, br * 1.45f, Color.WHITE);
                r.pop();
            }
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private void renderRowLabel(Renderer2D r, Page p, int slot, float x, float centerY, float open, boolean selected, float hover, float entered, float flip) {
        r.pushClip(x, centerY - 14, sidebarWidth - 9, 28);
        r.pushAlpha(open * Animation.clamp01(entered) * languageAlpha());
        float tx = x + LABEL_X - (1 - Animation.easeOutBack(open)) * 14;
        int color = Color.lerp(Theme.MUTED, Theme.TEXT, selected ? 1 : hover * 0.8f);
        float size = 11.5f;
        if (p.kind() == Kind.FAVORITES) {
            float roll = Animation.easeInOutCubic(flip);
            r.pushAlpha(1 - roll);
            r.text(Theme.MEDIUM, Lang.tr("Favorites"), tx, Theme.textY(Theme.MEDIUM, size, centerY - roll * 10), size, color);
            r.popAlpha();
            r.pushAlpha(roll);
            r.text(Theme.MEDIUM, Lang.tr("Recent"), tx, Theme.textY(Theme.MEDIUM, size, centerY + (1 - roll) * 10), size, color);
            r.popAlpha();
        } else {
            r.text(Theme.MEDIUM, Lang.tr(p.title()), tx, Theme.textY(Theme.MEDIUM, size, centerY), size, color);
        }

        float right = x + sidebarWidth - 17;
        int count = 0;
        int total = 0;
        if (p.kind() == Kind.CATEGORY) {
            for (Module m : pageModules(p.category(), module.mode.is("CherryPizza"))) {
                if (!Ruhtles.MODULES.available(m)) continue;
                total++;
                if (m.isEnabled()) count++;
            }
        } else if (p.kind() == Kind.FAVORITES) {
            count = GuiPrefs.favorites().size();
        }
        String key = String.valueOf(slot + 1);
        if (false && hover > 0.01f) {
            float kw = Math.max(15, Theme.MEDIUM.width(key, 8.5f) + 8);
            r.pushAlpha(hover);
            r.rect(right - kw, centerY - 7, kw, 14, 4, 0x14FFFFFF);
            r.text(Theme.MEDIUM, key, right - kw / 2 - Theme.MEDIUM.width(key, 8.5f) / 2, Theme.textY(Theme.MEDIUM, 8.5f, centerY), 8.5f, Theme.LABEL);
            r.popAlpha();
        }
        float badgeIn = Animation.easeOutBack(Animation.clamp01(open * 1.6f - 0.6f));
        boolean category = p.kind() == Kind.CATEGORY;
        if (false && (count > 0 || category && total > 0) && hover < 0.99f && badgeIn > 0.01f) {
            String text = category ? count + "/" + total : String.valueOf(count);
            float bw = Math.max(16, Theme.MEDIUM.width(text, 8.5f) + 10);
            r.push();
            r.translate(right - bw / 2, centerY);
            r.scale(badgeIn, badgeIn);
            r.translate(-(right - bw / 2), -centerY);
            r.pushAlpha(1 - hover);
            boolean any = count > 0;
            int pill = !category || !any ? 0x10FFFFFF : Color.multiplyAlpha(theme.accent, 0.2f);
            int ink = !category || !any ? Theme.MUTED : Color.lerp(theme.accent, Color.WHITE, 0.35f);
            r.rect(right - bw, centerY - 7, bw, 14, 7, pill);
            r.text(Theme.MEDIUM, text, right - bw / 2 - Theme.MEDIUM.width(text, 8.5f) / 2, Theme.textY(Theme.MEDIUM, 8.5f, centerY), 8.5f, ink);
            r.popAlpha();
            r.pop();
        }
        r.popAlpha();
        r.popClip();
    }

    private int modulesRevision = Ruhtles.MODULES.revision();

    /** Script modules come and go at runtime (dev.scripting): add cards for new ones, drop the cards of removed ones. */
    private void syncModuleCards() {
        if (modulesRevision == Ruhtles.MODULES.revision()) return;
        modulesRevision = Ruhtles.MODULES.revision();
        java.util.Set<Module> present = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        present.addAll(Ruhtles.MODULES.getAll());
        cards.keySet().removeIf(m -> !present.contains(m));
        layoutKey = "";
    }

    private void renderPage(Renderer2D r, float mainX, float y) {
        syncModuleCards();
        Page current = currentPage();
        boolean searching = searchingModules();

        List<ModuleCard> next = new ArrayList<>();
        if (searching) {
            String query = search.toLowerCase(Locale.ROOT);
            for (Module m : Ruhtles.MODULES.getAll()) {
                if (hasCard(m) && Ruhtles.MODULES.available(m) && m.name.toLowerCase(Locale.ROOT).contains(query)) next.add(cardFor(m));
            }
        } else if (current.kind() == Kind.SCRIPTS) {
            next.addAll(scriptCards(search));
        } else if (current.isList()) {
            for (Module m : current.kind() == Kind.FAVORITES ? favoritesSnapshot : recentSnapshot) {
                if (hasCard(m) && Ruhtles.MODULES.available(m)) next.add(cardFor(m));
            }
        } else if (current.category() != null) {
            for (Module m : pageModules(current.category(), module.mode.is("CherryPizza"))) {
                if (!(m instanceof dev.features.visuals.world.Sounds) && Ruhtles.MODULES.available(m)) next.add(cardFor(m));
            }
        }

        boolean filtering = onlyEnabled && (searching || current.category() != null || current.isList());
        String key = (searching ? "search:" + search : "page:" + page + (current.kind() == Kind.SCRIPTS ? ":" + search : "")) + ":" + module.mode.get() + (filtering ? ":on" : "");
        if (!key.equals(layoutKey)) {
            layoutKey = key;
            columns.clear();
            kept.clear();
        } else if (filtering) {
            for (ModuleCard card : shown) {
                if (!card.module.isEnabled()) kept.add(card);
            }
        }
        if (filtering) next.removeIf(card -> !card.module.isEnabled() && !kept.contains(card));
        if (dragCard != null && next.size() == shown.size() && next.containsAll(shown)) next = new ArrayList<>(shown);
        boolean favoritesPage = current.kind() == Kind.FAVORITES && !searching;
        for (ModuleCard card : cards.values()) card.setFaded(favoritesPage && !GuiPrefs.isFavorite(card.module));
        shown.clear();
        shown.addAll(next);
        for (ModuleCard card : shown) card.prepare(context);
        ModuleCard sounds = soundsCard();
        if (sounds != null && current.isSettings() && !searching) sounds.prepare(context);
        ModuleCard performance = performanceCard();
        if (performance != null && current.isSettings() && !searching) performance.prepare(context);

        String title = Lang.tr(searching ? "Search" : current.title());
        String sub;
        if (filtering) sub = Lang.format("%d enabled", shown.size());
        else if (searching) sub = shown.size() == 1 ? Lang.tr("1 result") : Lang.format("%d results", shown.size());
        else if (current.isSettings()) sub = greeting();
        else if (current.cosmetics()) sub = cosmeticsPage.subtitle(search);
        else if (current.kind() == Kind.SCRIPTS) sub = shown.size() == 1 ? Lang.tr("1 script module") : Lang.format("%d script modules", shown.size());
        else if (current.skins()) sub = skinsPage.subtitle(search);
        else sub = shown.size() == 1 ? Lang.tr("1 module") : Lang.format("%d modules", shown.size());
        if (!title.equals(shownTitle)) {
            previousTitle = shownTitle;
            previousSubtitle = subtitle;
            shownTitle = title;
            titleTime = 0;
        } else if (!sub.equals(subtitle) && !subtitle.isEmpty()) {
            subtitleBefore = subtitle;
            subtitleSwap.set(0);
        }
        subtitle = sub;

        renderHeader(r, mainX, y);

        float top = y + CONTENT_TOP;
        float viewHeight = WINDOW_HEIGHT - CONTENT_TOP;
        float leftX = mainX + CONTENT_X;
        float rightX = leftX + COLUMN_WIDTH + COLUMN_GAP;

        if (pressCard != null && dragCard == null && Math.hypot(mouse.x - pressX, mouse.y - pressY) > DRAG_START) {
            if (canDrag() && shown.contains(pressCard)) {
                dragCard = pressCard;
                dragOffsetX = pressX - pressCard.x();
                dragOffsetY = pressY - pressCard.y();
                close();
            }
            pressCard = null;
        }
        if (dragCard != null && (!shown.contains(dragCard) || !canDrag())) dropCard();
        settleTime += context.delta;
        if (dragCard != null) {
            if (mouse.y < top + 24) scrollTarget -= 420 * context.delta;
            else if (mouse.y > y + WINDOW_HEIGHT - 24) scrollTarget += 420 * context.delta;
            dragDrawX = mouse.x - dragOffsetX - leftX;
            dragDrawY = mouse.y - dragOffsetY - (top - scroll.get());
            reorderForDrag(dragDrawX, dragDrawY);
            columns.clear();
        }

        float leftHeight = 0;
        float rightHeight = 0;
        float[] positions = new float[shown.size() * 2];
        for (int i = 0; i < shown.size(); i++) {
            ModuleCard card = shown.get(i);
            float cardHeight = card.height();
            Integer column = columns.get(card);
            if (column == null) {
                column = rightHeight < leftHeight - 0.5f ? 1 : 0;
                columns.put(card, column);
            }
            if (column == 0) {
                positions[i * 2] = leftX;
                positions[i * 2 + 1] = leftHeight;
                leftHeight += cardHeight + CARD_GAP;
            } else {
                positions[i * 2] = rightX;
                positions[i * 2 + 1] = rightHeight;
                rightHeight += cardHeight + CARD_GAP;
            }
        }

        boolean gliding = dragCard != null || settleTime < SETTLE_SECONDS;
        for (int i = 0; i < shown.size(); i++) {
            ModuleCard card = shown.get(i);
            float slotX = positions[i * 2] - leftX;
            float slotY = positions[i * 2 + 1];
            if (card == dragCard) {
                dragSlotX = slotX;
                dragSlotY = slotY;
            }
            if (!gliding || Float.isNaN(card.slotX.get())) {
                card.slotX.set(slotX);
                card.slotY.set(slotY);
            } else {
                context.animate(card.slotX, slotX, 0.75f);
                context.animate(card.slotY, slotY, 0.75f);
            }
            positions[i * 2] = leftX + card.slotX.get();
            positions[i * 2 + 1] = card.slotY.get();
        }

        if (current.isSettings() && !searching) {
            float configHeight = configCard.height();
            ModuleCard soundsCard = soundsCard();
            float soundsHeight = soundsCard == null ? 0 : soundsCard.height() + CARD_GAP;
            leftHeight = Math.max(leftHeight, configHeight + CARD_GAP + rotationSpace() + soundsHeight);
            ModuleCard performanceCard = performanceCard();
            float performanceHeight = performanceCard == null ? 0 : performanceCard.height() + CARD_GAP;
            rightHeight = Math.max(rightHeight, profileHeight() + CARD_GAP + themeCard.height() + CARD_GAP + performanceHeight);
        }

        if (scrollTo != null) {
            int index = shown.indexOf(scrollTo);
            if (index >= 0) {
                scrollTarget = positions[index * 2 + 1] - 20;
                scrollTo.highlight();
            }
            scrollTo = null;
        }
        contentHeight = Math.max(leftHeight, rightHeight) + 24;
        scrollTarget = Math.clamp(scrollTarget, 0, Math.max(0, contentHeight - viewHeight));
        float scrolled = context.animate(scroll, scrollTarget, 1.1f);

        boolean hoverAllowed = context.hoverAllowed;
        context.hoverAllowed = hoverAllowed && context.mouseY >= top - 6 && context.mouseY < y + WINDOW_HEIGHT && popover == null;
        r.pushClip(mainX, top - 6, MAIN_WIDTH, viewHeight + 6);

        float leave = Animation.clamp01(pageTime / 0.22f);
        if (leave < 1 && !leaving.isEmpty()) {
            r.push();
            r.translate(0, -14 * Animation.easeInOutCubic(leave));
            r.pushAlpha(1 - leave);
            boolean allowed = context.hoverAllowed;
            context.hoverAllowed = false;
            for (ModuleCard card : leaving) {
                if (!shown.contains(card)) card.render(context, card.x(), card.y(), card.width(), 1);
            }
            context.hoverAllowed = allowed;
            r.popAlpha();
            r.pop();
        } else {
            leaving.clear();
        }

        float pageStart = Math.min(openTime, pageTime);
        if (dragCard != null) context.hoverAllowed = false;
        float lift = context.animate(dragLift, dragCard != null ? 1 : 0, 1.2f);
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i) == dragCard) {
                ModuleCard card = shown.get(i);
                r.rect(leftX + dragSlotX, top + dragSlotY - scrolled, COLUMN_WIDTH, card.height(), 10, Color.multiplyAlpha(Theme.CARD, 0.6f));
                continue;
            }
            float cardY = top + positions[i * 2 + 1] - scrolled;
            ModuleCard card = shown.get(i);
            if (cardY > y + WINDOW_HEIGHT + CULL_MARGIN || cardY + card.height() < top - CULL_MARGIN) {
                card.skip(positions[i * 2], cardY, COLUMN_WIDTH);
                continue;
            }
            float appear = Animation.stagger(pageStart, Math.min(i, 8) * 0.012f, 0.22f);
            card.render(context, positions[i * 2], cardY, COLUMN_WIDTH, appear);
        }

        if (dragCard != null) {
            ModuleCard card = dragCard;
            float cardX = leftX + dragDrawX;
            float cardY = top + dragDrawY - scrolled;
            float h = card.height();
            float s = 1 + 0.02f * lift;
            r.push();
            r.translate(cardX + COLUMN_WIDTH / 2, cardY + h / 2);
            r.scale(s, s);
            r.translate(-(cardX + COLUMN_WIDTH / 2), -(cardY + h / 2));
            r.shadow(cardX, cardY + 6, COLUMN_WIDTH, h, 10, 18, Color.multiplyAlpha(0xB0000000, lift));
            r.rect(cardX, cardY, COLUMN_WIDTH, h, 10, Theme.POPOVER);
            card.render(context, cardX, cardY, COLUMN_WIDTH, 1);
            r.pop();
        }

        if (current.isSettings() && !searching) {
            configCard.render(context, leftX, top - scrolled, COLUMN_WIDTH, Animation.stagger(pageStart, 0, 0.5f));
            if (showsRotations()) rotationCard.render(context, leftX, top - scrolled + configCard.height() + CARD_GAP, COLUMN_WIDTH, Animation.stagger(pageStart, 0.08f, 0.5f));
            ModuleCard soundsCard = soundsCard();
            if (soundsCard != null) {
                soundsCard.render(context, leftX, top - scrolled + configCard.height() + CARD_GAP + rotationSpace(), COLUMN_WIDTH, Animation.stagger(pageStart, 0.18f, 0.5f));
            }
            renderProfile(r, rightX, top - scrolled, Animation.stagger(pageStart, 0.06f, 0.5f));
            themeCard.render(context, rightX, top - scrolled + profileHeight() + CARD_GAP, COLUMN_WIDTH, Animation.stagger(pageStart, 0.12f, 0.5f));
            ModuleCard performanceCard = performanceCard();
            if (performanceCard != null) {
                performanceCard.render(context, rightX, top - scrolled + profileHeight() + CARD_GAP + themeCard.height() + CARD_GAP, COLUMN_WIDTH,
                    Animation.stagger(pageStart, 0.22f, 0.5f));
            }
        }

        if (current.cosmetics() && !searching) {
            cosmeticsPage.render(context, leftX, top, MAIN_WIDTH - CONTENT_X * 2, y + WINDOW_HEIGHT - 4, Animation.stagger(pageStart, 0, 0.5f), search);
        }
        if (current.skins() && !searching) {
            skinsPage.render(context, leftX, top, MAIN_WIDTH - CONTENT_X * 2, y + WINDOW_HEIGHT - 4, Animation.stagger(pageStart, 0, 0.5f), search);
        }

        String emptyTitle = null;
        String emptyText = null;
        if (shown.isEmpty() && searching && !filtering) {
            emptyTitle = Lang.tr("Nothing found");
            emptyText = Lang.format("No module matches \"%s\"", search);
        } else if (shown.isEmpty() && filtering) {
            emptyTitle = Lang.tr("Nothing enabled");
            emptyText = Lang.tr("The dot next to the search shows every module again");
        } else if (shown.isEmpty() && current.kind() == Kind.FAVORITES && !searching) {
            emptyTitle = Lang.tr("No favorites yet");
            emptyText = Lang.tr("Hover a card and click the star next to its name");
        } else if (shown.isEmpty() && current.kind() == Kind.SCRIPTS && search.isEmpty()) {
            emptyTitle = Lang.tr("No scripts yet");
            emptyText = Lang.tr("The plus at the top makes one and opens the editor");
        } else if (shown.isEmpty() && current.kind() == Kind.SCRIPTS) {
            emptyTitle = Lang.tr("Nothing found");
            emptyText = Lang.format("No script matches \"%s\"", search);
        } else if (shown.isEmpty() && current.kind() == Kind.RECENT && !searching) {
            emptyTitle = Lang.tr("Nothing here yet");
            emptyText = Lang.tr("The modules you toggle or tune show up here");
        }
        if (emptyTitle != null) {
            float empty = Animation.easeOutBack(Animation.clamp01(Math.min(titleTime, pageTime) * 3));
            r.pushAlpha(Animation.clamp01(empty));
            float cx = mainX + MAIN_WIDTH / 2;
            float cy = top + (y + WINDOW_HEIGHT - top) * 0.38f + (1 - empty) * 6;
            r.centeredText(Theme.MEDIUM, emptyTitle, cx, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, cy + 4), Theme.NAME_SIZE, Theme.LABEL);
            r.centeredText(Theme.REGULAR, emptyText, cx, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cy + 20), Theme.DESCRIPTION_SIZE, Theme.MUTED);
            r.popAlpha();
        }

        r.popClip();
        context.hoverAllowed = hoverAllowed;

        r.verticalGradient(mainX, top - 6, MAIN_WIDTH, 10, 0, Color.BLACK, 0x00000000);
        for (int i = 0; i < 5; i++) {
            r.pushClip(mainX, top - 6 + i * 2, MAIN_WIDTH, 2);
            r.pushAlpha(1 - (i + 0.5f) / 5);
            pageTint(r, mainX - 1, y, MAIN_WIDTH + 1, WINDOW_HEIGHT);
            r.popAlpha();
            r.popClip();
        }
        r.verticalGradient(mainX, y + WINDOW_HEIGHT - 26, MAIN_WIDTH, 26, RADIUS, 0x00000000, Color.BLACK);

        float overflow = contentHeight - viewHeight;
        float bar = context.animate(scrollbar, overflow > 1 ? 1 : 0);
        if (bar > 0.01f && overflow > 1) {
            float trackHeight = viewHeight - 30;
            float thumbHeight = Math.max(24, trackHeight * viewHeight / contentHeight);
            float thumbY = top + (trackHeight - thumbHeight) * (scrolled / overflow);
            r.rect(mainX + MAIN_WIDTH - 8, thumbY, 2.5f, thumbHeight, 1.25f, Color.multiplyAlpha(0x33FFFFFF, bar));
        }

        if (!scriptEditor.visible()) renderNotice(r, mainX, y);
    }

    private void pageTint(Renderer2D r, float x, float y, float width, float height) {
        int clear = Color.withAlpha(theme.accent, 0);
        r.gradient(x, y, width, height, 0, RADIUS, RADIUS, 0, clear, Color.withAlpha(theme.accent, 0.12f), clear, clear);
    }

    private void renderHeader(Renderer2D r, float mainX, float y) {
        float headerIn = Animation.easeOutCubic(Animation.stagger(openTime, 0.3f, 0.5f));
        r.pushAlpha(headerIn);
        r.push();
        r.translate(0, (1 - headerIn) * -8);

        float textX = mainX + CONTENT_X;
        float swap = Animation.clamp01(titleTime / 0.35f);
        float titleBaseline = y + 39.4f;
        float subtitleBaseline = y + 55.5f;
        float slots = context.animate(langSlot, (onSettingsPage() ? 0 : 1) + (foldAvailable() ? 1 : 0), 1.1f);
        langX = SEARCH_X - (FILTER_GAP + SEARCH_HEIGHT) * slots;
        float tabsShown = context.animate(listTabsShown, currentPage().isList() && !searchingModules() ? 1 : 0, 1.1f);
        r.pushClip(mainX, y + 18, langX - 10 - (LIST_TABS_WIDTH + FILTER_GAP) * tabsShown, 46);
        if (swap < 1 && !previousTitle.isEmpty()) {
            float out = Animation.easeInOutCubic(swap);
            r.pushAlpha(1 - out);
            r.text(Theme.BOLD, previousTitle, textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, titleBaseline - out * 14), Theme.TITLE_SIZE, Theme.TEXT);
            r.text(Theme.REGULAR, previousSubtitle, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, subtitleBaseline - out * 10), Theme.SUBTITLE_SIZE, Theme.MUTED);
            r.popAlpha();
        }
        float in = Animation.easeOutBack(swap);
        r.pushAlpha(Animation.clamp01(swap * 1.5f));
        drawTyped(r, shownTitle, textX, Theme.baseline(Theme.BOLD, Theme.TITLE_SIZE, titleBaseline + (1 - in) * 14), swap);
        float roll = context.animate(subtitleSwap, 1, 1.5f);
        if (roll < 1 && swap >= 1) {
            float out = Animation.easeInOutCubic(roll);
            r.pushAlpha(1 - out);
            r.text(Theme.REGULAR, subtitleBefore, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, subtitleBaseline - out * 7), Theme.SUBTITLE_SIZE, Theme.MUTED);
            r.popAlpha();
            r.pushAlpha(Animation.clamp01(roll * 1.4f));
            r.text(Theme.REGULAR, subtitle, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, subtitleBaseline + (1 - Animation.easeOutBack(roll)) * 7), Theme.SUBTITLE_SIZE,
                Color.lerp(context.theme.accent, Theme.MUTED, out));
            r.popAlpha();
        } else {
            r.text(Theme.REGULAR, subtitle, textX, Theme.baseline(Theme.REGULAR, Theme.SUBTITLE_SIZE, subtitleBaseline + (1 - in) * 10), Theme.SUBTITLE_SIZE, Theme.MUTED);
        }
        r.popAlpha();
        r.popClip();

        renderSearch(r, mainX + SEARCH_X, y + SEARCH_Y);
        renderFilter(r, mainX + SEARCH_X - FILTER_GAP - SEARCH_HEIGHT, y + SEARCH_Y);
        renderFold(r, mainX + foldX(0), y + SEARCH_Y);
        renderConsoleButton(r, mainX + consoleX(), y + SEARCH_Y);
        renderFolderButton(r, mainX + folderX(), y + SEARCH_Y);
        renderListTabs(r, mainX + listTabsX(), y + SEARCH_Y, tabsShown);

        r.pop();
        r.popAlpha();
    }

    private void drawTyped(Renderer2D r, String text, float x, float y, float progress) {
        if (progress >= 1) {
            r.text(Theme.BOLD, text, x, y, Theme.TITLE_SIZE, Theme.TEXT);
            return;
        }

        float letterX = x;
        int count = text.codePointCount(0, text.length());
        int index = 0;
        for (int offset = 0; offset < text.length(); ) {
            int codepoint = text.codePointAt(offset);
            String letter = Character.toString(codepoint);
            float t = Animation.stagger(progress, index * (0.5f / Math.max(count, 1)), 0.5f);
            float drop = (1 - Animation.easeOutBack(t)) * -6;
            r.text(Theme.BOLD, letter, letterX, y + drop, Theme.TITLE_SIZE, Color.withAlpha(Color.WHITE, Animation.clamp01(t * 2)));
            letterX += Theme.BOLD.width(text.substring(0, offset + Character.charCount(codepoint)), Theme.TITLE_SIZE) - Theme.BOLD.width(text.substring(0, offset), Theme.TITLE_SIZE);
            offset += Character.charCount(codepoint);
            index++;
        }
    }

    private void renderSearch(Renderer2D r, float x, float y) {
        boolean active = searchFocused || !search.isEmpty();
        float focus = context.animate(searchFocus, active ? 1 : 0, 1.2f);
        float hover = context.animate(searchHover, context.isHovered(x, y, SEARCH_WIDTH, SEARCH_HEIGHT) ? 1 : 0, 1.2f);
        float wiggle = context.spring(searchWiggle, 0, 500, 12);
        float radius = SEARCH_HEIGHT / 2;
        float centerY = y + SEARCH_HEIGHT / 2;

        r.rect(x, y, SEARCH_WIDTH, SEARCH_HEIGHT, radius, Color.lerp(Theme.FIELD, 0x12FFFFFF, Math.max(hover * 0.6f, focus)));

        float iconX = x + 16;
        r.push();
        r.rotate(wiggle * 12, iconX, centerY);
        Icons.search(r, iconX - 0.5f, centerY - 0.5f, 3.6f, Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(focus, hover * 0.5f)));
        r.pop();

        float textX = x + 30;
        float textY = Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, centerY);
        r.pushClip(x + 26, y, SEARCH_WIDTH - 60, SEARCH_HEIGHT);
        float caretX = textX;
        if (search.isEmpty()) {
            r.text(Theme.REGULAR, Lang.tr(currentPage().cosmetics() ? "Search cosmetics" : currentPage().skins() ? "Search weapons" : "Search modules"), textX + 4 * focus, textY, Theme.LABEL_SIZE, Color.multiplyAlpha(Theme.MUTED, 1 - 0.35f * focus));
        } else {
            String shownText = search;
            while (shownText.length() > 1 && Theme.MEDIUM.width(shownText, Theme.LABEL_SIZE) > SEARCH_WIDTH - 68) {
                shownText = shownText.substring(shownText.offsetByCodePoints(0, 1));
            }
            r.text(Theme.MEDIUM, shownText, textX, textY, Theme.LABEL_SIZE, Theme.TEXT);
            caretX = textX + Theme.MEDIUM.width(shownText, Theme.LABEL_SIZE) + 1;
        }
        if (active) {
            float blink = (float) (0.5 + 0.5 * Math.cos(time * 7));
            r.rect(caretX, centerY - 5.5f, 1, 11, 0.5f, Color.withAlpha(Color.WHITE, 0.85f * blink * focus));
        }
        r.popClip();

        float right = x + SEARCH_WIDTH - 9;
        if (search.isEmpty()) {
            String hint = searchFocused ? "Esc" : "Ctrl F";
            float hintWidth = Theme.MEDIUM.width(hint, Theme.HINT_SIZE);
            float capWidth = hintWidth + 10;
            float capHeight = 16;
            float capX = right - capWidth;
            r.rect(capX, centerY - capHeight / 2, capWidth, capHeight, 5, 0x0AFFFFFF);
            r.text(Theme.MEDIUM, hint, capX + 5, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, centerY), Theme.HINT_SIZE, Theme.MUTED);
        } else {
            boolean overClear = context.isHovered(x + SEARCH_WIDTH - 28, y, 28, SEARCH_HEIGHT);
            float clear = context.animate(searchClearHover, overClear ? 1 : 0, 1.4f);
            float cx = right - 7;
            r.circle(cx, centerY, 7, Color.lerp(0x14FFFFFF, 0x2EFFFFFF, clear));
            r.push();
            r.rotate(clear * 90, cx, centerY);
            Icons.cross(r, cx, centerY, 5, Color.lerp(Theme.LABEL, Theme.TEXT, clear));
            r.pop();
        }
    }

    private void renderFilter(Renderer2D r, float x, float y) {
        float visible = context.animate(filterShown, onSettingsPage() ? 0 : 1, 1.1f);
        if (visible <= 0.01f) return;
        float size = SEARCH_HEIGHT;
        boolean over = visible > 0.9f && context.isHovered(x, y, size, size);
        if (onScriptsPage()) {
            if (over) context.tooltip(Lang.tr("New script"), Lang.tr("Creates a script from the template and opens the editor"));
            float hv = context.animate(filterHover, over ? 1 : 0, 1.2f);
            float pp = context.spring(filterPop, 0, 420, 13);
            r.pushAlpha(visible);
            r.circle(x + size / 2, y + size / 2, size / 2, Color.lerp(Theme.FIELD, context.theme.accent(0.35f), hv));
            r.push();
            r.rotate(hv * 90 + pp * 10, x + size / 2, y + size / 2);
            r.icon(IconFont.PLUS, x + size / 2, y + size / 2, 12, Color.lerp(Theme.LABEL, Theme.TEXT, hv));
            r.pop();
            r.popAlpha();
            return;
        }
        if (over) {
            context.tooltip(Lang.tr("Only enabled"), Lang.tr(onlyEnabled ? "Click to show every module again" : "Shows only the modules that are on"));
        }
        float hover = context.animate(filterHover, over ? 1 : 0, 1.2f);
        float on = context.animate(filterOn, onlyEnabled ? 1 : 0, 1.1f);
        float pop = context.spring(filterPop, 0, 420, 13);
        float centerX = x + size / 2;
        float centerY = y + size / 2;

        r.pushAlpha(visible);
        r.circle(centerX, centerY, size / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.6f));
        float ring = 4.2f * (1 + pop * 0.08f);
        if (on > 0.01f) r.circle(centerX, centerY, ring + 3 * on, Color.multiplyAlpha(context.theme.accent, 0.12f * on));
        r.circleOutline(centerX, centerY, ring, 1.3f, Color.lerp(Color.lerp(Theme.MUTED, Theme.TEXT, hover * 0.5f), context.theme.accent, on));
        if (on > 0.01f) r.circle(centerX, centerY, (ring - 0.2f) * on, context.theme.accent);
        r.popAlpha();
    }

    private static float foldX(float offset) {
        return SEARCH_X - (FILTER_GAP + SEARCH_HEIGHT) * 2 + offset;
    }

    private boolean foldAvailable() {
        if (onSettingsPage()) return false;
        return !onCosmeticsPage() || searchingModules();
    }

    private boolean anyExpanded() {
        for (ModuleCard card : shown) {
            if (card.isExpanded()) return true;
        }
        return false;
    }

    private void renderFold(Renderer2D r, float x, float y) {
        float visible = context.animate(foldShown, foldAvailable() ? 1 : 0, 1.1f);
        if (visible <= 0.01f) return;
        float size = SEARCH_HEIGHT;
        boolean collapse = anyExpanded();
        boolean over = visible > 0.9f && context.isHovered(x, y, size, size);
        if (onScriptsPage()) {
            if (over) context.tooltip(Lang.tr("Reload all"), Lang.tr("Compiles every script again"));
            float hv = context.animate(foldHover, over ? 1 : 0, 1.2f);
            r.pushAlpha(visible);
            r.circle(x + size / 2, y + size / 2, size / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, hv * 0.6f));
            r.push();
            r.rotate(hv * 180, x + size / 2, y + size / 2);
            r.icon(IconFont.LUM_REFRESH, x + size / 2, y + size / 2, 12, Color.lerp(Theme.MUTED, Theme.TEXT, hv * 0.6f));
            r.pop();
            r.popAlpha();
            return;
        }
        if (over) context.tooltip(Lang.tr(collapse ? "Collapse all" : "Expand all"), Lang.tr(collapse ? "Folds every card on this page" : "Unfolds every card on this page"));
        float hover = context.animate(foldHover, over ? 1 : 0, 1.2f);
        float flip = context.animate(foldFlip, collapse ? 0 : 1, 1.1f);
        float pop = context.spring(foldPop, 0, 420, 13);
        float centerX = x + size / 2;
        float centerY = y + size / 2;
        r.pushAlpha(visible);
        r.circle(centerX, centerY, size / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.6f));
        int color = Color.lerp(Theme.MUTED, Theme.TEXT, hover * 0.6f);
        float gap = 2.6f + pop * 0.4f;
        Icons.chevron(r, centerX, centerY - gap, 7, flip, color);
        Icons.chevron(r, centerX, centerY + gap, 7, 1 - flip, color);
        r.popAlpha();
    }

    private void renderLanguage(Renderer2D r, float x, float y) {
        float size = SEARCH_HEIGHT;
        boolean over = context.isHovered(x, y, size, size);
        if (over) context.tooltip(Lang.tr("Language"), Lang.russian() ? "Нажми, чтобы переключить на английский" : "Click to switch the menu to Russian");
        float hover = context.animate(langHover, over ? 1 : 0, 1.2f);
        float roll = context.animate(langRoll, 1, 1.4f);
        float pop = context.spring(langPop, 0, 420, 13);
        float centerX = x + size / 2;
        float centerY = y + size / 2;
        r.circle(centerX, centerY, size / 2 * (1 + pop * 0.04f), Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.6f));
        if (hover > 0.01f) r.circleOutline(centerX, centerY, size / 2 - 0.5f, 1, Color.multiplyAlpha(context.theme.accent, 0.35f * hover));
        float textSize = 9.5f * (1 + pop * 0.08f);
        int color = Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(hover * 0.7f, 1 - roll));
        r.pushClip(x, centerY - 9, size, 18);
        float eased = Animation.easeInOutCubic(roll);
        if (roll < 1 && !langPrevious.isEmpty()) {
            float width = Theme.MEDIUM.width(langPrevious, textSize);
            r.pushAlpha(1 - eased);
            r.text(Theme.MEDIUM, langPrevious, centerX - width / 2, Theme.textY(Theme.MEDIUM, textSize, centerY - eased * 12), textSize, color);
            r.popAlpha();
        }
        String code = Lang.code();
        float width = Theme.MEDIUM.width(code, textSize);
        r.pushAlpha(Animation.clamp01(roll * 1.4f));
        r.text(Theme.MEDIUM, code, centerX - width / 2, Theme.textY(Theme.MEDIUM, textSize, centerY + (1 - Animation.easeOutBack(roll)) * 12), textSize,
            Color.lerp(context.theme.accent, color, eased));
        r.popAlpha();
        r.popClip();
    }

    private static final float LIST_TABS_WIDTH = 68;

    private float listTabsX() {
        return langX - FILTER_GAP - LIST_TABS_WIDTH;
    }

    private void renderListTabs(Renderer2D r, float x, float y, float shown) {
        if (shown <= 0.01f) return;
        float h = SEARCH_HEIGHT;
        float w = LIST_TABS_WIDTH;
        boolean recent = currentPage().kind() == Kind.RECENT;
        boolean over = shown > 0.9f && context.isHovered(x, y, w, h);
        boolean overLeft = over && context.mouseX < x + w / 2;
        if (over) {
            context.tooltip(overLeft ? Lang.tr("Favorites") : Lang.tr("Recent"), overLeft ? Lang.tr("The modules you starred")
                : Lang.format("The last %d modules you toggled or tuned", GuiPrefs.RECENT_SIZE));
        }
        float hover = context.animate(listTabsHover, over ? 1 : 0, 1.2f);
        float slide = context.animate(listTabsSlide, recent ? 1 : 0, 1.3f);
        float eased = Animation.easeOutBack(slide);
        float in = Animation.easeOutBack(shown);
        r.pushAlpha(Animation.clamp01(shown * 1.4f));
        r.push();
        r.translate((1 - in) * 14, 0);
        r.rect(x, y, w, h, h / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, hover * 0.4f));
        float pad = 3;
        float knob = w / 2 - pad;
        float knobX = x + pad + eased * (w / 2 - pad);
        r.rect(knobX, y + pad, knob, h - pad * 2, (h - pad * 2) / 2, Color.multiplyAlpha(context.theme.accent, 0.22f));
        float cy = y + h / 2;
        int on = Theme.TEXT;
        int off = Theme.MUTED;
        r.icon(IconFont.BOLD_STAR, x + w / 4 + pad / 2, cy, 12 * (1 + (1 - slide) * 0.06f), Color.lerp(on, off, slide));
        r.icon(IconFont.BOLD_CLOCK, x + w * 3 / 4 - pad / 2, cy, 12 * (1 + slide * 0.06f), Color.lerp(off, on, slide));
        r.pop();
        r.popAlpha();
    }

    private boolean overListTabs(float mx, float my) {
        if (!currentPage().isList() || searchingModules()) return false;
        float x = windowX + sidebarWidth + listTabsX();
        float y = windowY + SEARCH_Y;
        return mx >= x && mx < x + LIST_TABS_WIDTH && my >= y && my < y + SEARCH_HEIGHT;
    }

    private boolean overLanguage(float mx, float my) {
        float x = windowX + sidebarWidth + langX;
        float y = windowY + SEARCH_Y;
        return mx >= x && mx < x + SEARCH_HEIGHT && my >= y && my < y + SEARCH_HEIGHT;
    }

    private void toggleLanguage() {
        if (languagePending) return;
        languagePending = true;
        languageTime = 0;
        langPop.kick(10);
        float cx = windowX + sidebarWidth + langX + SEARCH_HEIGHT / 2;
        float cy = windowY + SEARCH_Y + SEARCH_HEIGHT / 2;
        particles.burst(cx, cy, 7, Particles.Kind.SPARKLE, theme.accent, 45);
        close();
    }

    private void updateLanguageSwitch(float delta) {
        if (languageTime < 0) return;
        languageTime += delta * Math.max(0.5f, theme.speed / 14);
        if (languagePending && languageTime >= LANGUAGE_SWAP) {
            languagePending = false;
            langPrevious = Lang.code();
            Lang.toggle();
            langRoll.set(0);
        }
        if (languageTime >= LANGUAGE_END) languageTime = -1;
    }

    private float languageDip() {
        if (languageTime < 0) return 0;
        if (languageTime < LANGUAGE_SWAP) return Animation.easeInOutCubic(languageTime / LANGUAGE_SWAP);
        return 1 - Animation.easeOutCubic(Animation.clamp01((languageTime - LANGUAGE_SWAP) / (LANGUAGE_END - LANGUAGE_SWAP)));
    }

    private float languageAlpha() {
        return 1 - 0.85f * languageDip();
    }

    private void renderLanguageSweep(Renderer2D r, float x, float y) {
        if (languageTime < 0) return;
        float t = Animation.easeInOutCubic(Animation.clamp01(languageTime / LANGUAGE_END));
        float band = 70;
        float bx = x - band + (windowWidth() + band * 2) * t;
        float alpha = (float) Math.sin(Math.PI * t);
        r.pushClip(x, y, windowWidth(), WINDOW_HEIGHT, RADIUS);
        r.shadow(bx - band / 2, y - 20, band, WINDOW_HEIGHT + 40, band / 2, 40, Color.multiplyAlpha(theme.accent, 0.10f * alpha));
        r.shadow(bx - 6, y - 20, 12, WINDOW_HEIGHT + 40, 6, 14, Color.multiplyAlpha(Color.WHITE, 0.05f * alpha));
        r.popClip();
    }

    private boolean overFold(float mx, float my) {
        float x = windowX + sidebarWidth + foldX(0);
        float y = windowY + SEARCH_Y;
        return foldAvailable() && mx >= x && mx < x + SEARCH_HEIGHT && my >= y && my < y + SEARCH_HEIGHT;
    }

    private void toggleFold() {
        boolean collapse = anyExpanded();
        for (ModuleCard card : shown) card.setExpanded(!collapse);
        foldPop.kick(10);
        close();
    }

    private static float consoleX() {
        return foldX(-2 * (FILTER_GAP + SEARCH_HEIGHT));
    }

    private void renderConsoleButton(Renderer2D r, float x, float y) {
        float visible = context.animate(consoleShown, onScriptsPage() ? 1 : 0, 1.1f);
        if (visible <= 0.01f) return;
        float size = SEARCH_HEIGHT;
        boolean over = visible > 0.9f && context.isHovered(x, y, size, size);
        if (over) context.tooltip(Lang.tr("Console"), Lang.tr("Script logs, compile results and errors, opens beside the menu"));
        float hv = context.animate(consoleHover, over ? 1 : 0, 1.2f);
        boolean on = scriptConsole.isOpen();
        float cx = x + size / 2;
        float cy = y + size / 2;
        r.pushAlpha(visible);
        r.circle(cx, cy, size / 2, on ? context.theme.accent(0.35f + 0.15f * hv) : Color.lerp(Theme.FIELD, 0x12FFFFFF, hv * 0.6f));
        String glyph = ">_";
        r.text(Theme.BOLD, glyph, cx - Theme.BOLD.width(glyph, 10.5f) / 2, Theme.textY(Theme.BOLD, 10.5f, cy), 10.5f, on ? Theme.TEXT : Color.lerp(Theme.MUTED, Theme.TEXT, hv * 0.6f));
        r.popAlpha();
    }

    private static float folderX() {
        return foldX(-(FILTER_GAP + SEARCH_HEIGHT));
    }

    private void renderFolderButton(Renderer2D r, float x, float y) {
        float visible = context.animate(folderShown, onScriptsPage() ? 1 : 0, 1.1f);
        if (visible <= 0.01f) return;
        float size = SEARCH_HEIGHT;
        boolean over = visible > 0.9f && context.isHovered(x, y, size, size);
        if (over) context.tooltip(Lang.tr("Open folder"), Lang.tr("The folder with the script files"));
        float hv = context.animate(folderHover, over ? 1 : 0, 1.2f);
        r.pushAlpha(visible);
        r.circle(x + size / 2, y + size / 2, size / 2, Color.lerp(Theme.FIELD, 0x12FFFFFF, hv * 0.6f));
        r.icon(IconFont.FOLDER, x + size / 2, y + size / 2, 12, Color.lerp(Theme.MUTED, Theme.TEXT, hv * 0.6f));
        r.popAlpha();
    }

    private boolean overFolderButton(float mx, float my) {
        float x = windowX + sidebarWidth + folderX();
        float y = windowY + SEARCH_Y;
        return onScriptsPage() && mx >= x && mx < x + SEARCH_HEIGHT && my >= y && my < y + SEARCH_HEIGHT;
    }

    private boolean overConsoleButton(float mx, float my) {
        float x = windowX + sidebarWidth + consoleX();
        float y = windowY + SEARCH_Y;
        return onScriptsPage() && mx >= x && mx < x + SEARCH_HEIGHT && my >= y && my < y + SEARCH_HEIGHT;
    }

    private boolean overFilter(float mx, float my) {
        float x = windowX + sidebarWidth + SEARCH_X - FILTER_GAP - SEARCH_HEIGHT;
        float y = windowY + SEARCH_Y;
        return !onSettingsPage() && mx >= x && mx < x + SEARCH_HEIGHT && my >= y && my < y + SEARCH_HEIGHT;
    }

    private void toggleFilter() {
        onlyEnabled = !onlyEnabled;
        filterPop.kick(10);
        close();
        leaving.clear();
        leaving.addAll(shown);
        kept.clear();
        pageTime = 0;
        previousPage = page;
        scrollTarget = 0;
    }

    private static String greeting() {
        int hour = java.time.LocalTime.now().getHour();
        String part = hour >= 5 && hour < 12 ? "Good morning" : hour >= 12 && hour < 18 ? "Good afternoon" : hour >= 18 && hour < 23 ? "Good evening" : "Good night";
        return Lang.tr(part) + ", " + dev.features.misc.StreamerMode.self(Profile.get().name());
    }

    private float profileHeight() {
        return 112;
    }

    private void renderProfile(Renderer2D r, float x, float y, float appear) {
        float height = profileHeight();
        float eased = Animation.easeOutBack(appear);
        r.push();
        r.translate(0, (1 - eased) * 18);
        r.pushAlpha(Animation.clamp01(appear * 1.6f));
        r.rect(x, y, COLUMN_WIDTH, height, 10, Theme.CARD);

        float avatarX = x + ModuleCard.PADDING + 19;
        float avatarY = y + ModuleCard.PADDING + 19;
        float bob = (float) Math.sin(time * 2) * 1.2f;
        r.texture(Profile.get().avatar(), avatarX - 19, avatarY - 19 + bob, 38, 38, 19, Color.WHITE);
        r.circleOutline(avatarX, avatarY + bob, 19, 1, 0x1FFFFFFF);

        String name = dev.features.misc.StreamerMode.self(Profile.get().name());
        float textX = avatarX + 29;
        String shownName = Theme.MEDIUM.trim(name, Theme.NAME_SIZE, COLUMN_WIDTH - 90);
        r.text(Theme.MEDIUM, shownName, textX, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, avatarY), Theme.NAME_SIZE, Theme.TEXT);
        if (theme.particles) {
            Particles.sparkle(r, textX + Theme.MEDIUM.width(shownName, Theme.NAME_SIZE) + 8, avatarY - 9, 2.6f + (float) Math.sin(time * 4) * 0.6f, time * 40, Color.multiplyAlpha(theme.accent, 0.8f));
        }

        int enabled = 0;
        int total = 0;
        for (Module m : Ruhtles.MODULES.getAll()) {
            if (!m.savesEnabledState() || !Ruhtles.MODULES.available(m)) continue;
            total++;
            if (m.isEnabled()) enabled++;
        }

        float rowY = y + 60;
        float inner = COLUMN_WIDTH - ModuleCard.PADDING * 2;
        float labelX = x + ModuleCard.PADDING;
        r.text(Theme.REGULAR, Lang.tr("Modules enabled"), labelX, Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, rowY + 11.4f), Theme.LABEL_SIZE, Theme.LABEL);
        String value = enabled + "/" + total;
        r.text(Theme.MEDIUM, value, labelX + inner - Theme.MEDIUM.width(value, Theme.LABEL_SIZE), Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, rowY + 11.4f), Theme.LABEL_SIZE, Theme.TEXT);
        float progress = total == 0 ? 0 : enabled / (float) total;
        float grow = Animation.easeOutCubic(Animation.stagger(appear, 0.3f, 0.7f));
        r.rect(labelX, rowY + 22.4f, inner, 4, 2, Theme.TRACK);
        r.rect(labelX, rowY + 22.4f, Math.max(4, inner * progress * grow), 4, 2, theme.accent);
        r.popAlpha();
        r.pop();
    }

    private void renderPopovers(Renderer2D r, float delta) {
        if (closingPopover != null) {
            float open = closingPopoverOpen.update(0, delta, theme.speed * 1.6f);
            if (open <= 0.01f) closingPopover = null;
            else closingPopover.render(context, open);
        }
        if (popover != null) {
            boolean hoverAllowed = context.hoverAllowed;
            context.hoverAllowed = !closing;
            popover.render(context, popoverOpen.update(1, delta, theme.speed * 0.9f));
            context.hoverAllowed = hoverAllowed;
        }
    }

    private void renderNotice(Renderer2D r, float mainX, float y) {
        boolean show = !notice.isEmpty() && System.currentTimeMillis() - noticeAt < NOTICE_MS;
        float alpha = context.animate(noticeAnimation, show ? 1 : 0, 0.9f);
        if (alpha <= 0.01f) return;

        float pop = context.spring(noticePop, 0, 400, 14);
        float textWidth = Theme.MEDIUM.width(notice, Theme.LABEL_SIZE);
        float boxWidth = textWidth + 40;
        float boxHeight = 28;
        float boxX = mainX + (MAIN_WIDTH - boxWidth) / 2;
        float boxY = y + WINDOW_HEIGHT - 16 - boxHeight + (1 - Animation.easeOutBack(alpha)) * 22;
        int color = noticeError ? Theme.ERROR : theme.accent;

        r.pushAlpha(alpha);
        r.push();
        float scale = 1 + pop * 0.03f;
        r.translate(boxX + boxWidth / 2, boxY + boxHeight / 2);
        r.scale(scale, scale);
        r.translate(-(boxX + boxWidth / 2), -(boxY + boxHeight / 2));
        r.shadow(boxX, boxY + 3, boxWidth, boxHeight, boxHeight / 2, 12, 0x99000000);
        r.rect(boxX, boxY, boxWidth, boxHeight, boxHeight / 2, Theme.POPOVER);
        float iconX = boxX + 15;
        float iconY = boxY + boxHeight / 2;
        r.circle(iconX, iconY, 7, Color.multiplyAlpha(color, 0.18f));
        if (noticeError) {
            r.rect(iconX - 0.7f, iconY - 3.6f, 1.4f, 4.2f, 0.7f, color);
            r.circle(iconX, iconY + 2.6f, 0.8f, color);
        } else {
            Icons.check(r, iconX, iconY, 11, Animation.clamp01(alpha * 1.3f), color);
        }
        r.text(Theme.MEDIUM, notice, boxX + 28, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, iconY), Theme.LABEL_SIZE, Theme.TEXT);
        r.pop();
        r.popAlpha();
    }

    private void renderTooltip(Renderer2D r, float width, float height, float delta) {
        String title = context.tooltipTitle;
        if (title != null && title.equals(tooltipTitle)) {
            tooltipTime += delta;
        } else {
            tooltipTime = 0;
            if (title != null) {
                tooltipTitle = title;
                tooltipText = context.tooltipText;
            }
        }

        boolean show = title != null && tooltipTime > 0.45f && popover == null && !dragging;
        float alpha = context.animate(tooltipAnimation, show ? 1 : 0, 1.3f);
        if (alpha <= 0.01f || tooltipTitle == null || tooltipText == null) return;

        float boxWidth = Math.max(Theme.MEDIUM.width(tooltipTitle, Theme.LABEL_SIZE), Theme.REGULAR.width(tooltipText, Theme.DESCRIPTION_SIZE)) + 20;
        float boxHeight = 36;
        float x = Math.clamp(context.mouseX + 12, 4, Math.max(4, width - boxWidth - 4));
        float y = Math.clamp(context.mouseY + 14, 4, Math.max(4, height - boxHeight - 4));
        y += (1 - Animation.easeOutBack(alpha)) * 5;

        r.pushAlpha(alpha);
        r.shadow(x, y + 3, boxWidth, boxHeight, 8, 12, 0x99000000);
        r.rect(x, y, boxWidth, boxHeight, 8, Theme.POPOVER);
        r.outline(x, y, boxWidth, boxHeight, 8, 1, Theme.FIELD_BORDER);
        r.text(Theme.MEDIUM, tooltipTitle, x + 10, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 12.5f), Theme.LABEL_SIZE, Theme.TEXT);
        r.text(Theme.REGULAR, tooltipText, x + 10, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, y + 25.5f), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        r.popAlpha();
    }

    public float @Nullable [] moduleRowBounds(Module module) {
        ModuleCard card = cards.get(module);
        if (card == null || !shown.contains(card)) return null;
        float top = windowY + CONTENT_TOP;
        if (card.y() + ModuleCard.HEADER_HEIGHT < top || card.y() > windowY + WINDOW_HEIGHT) return null;
        return toScreen(new float[] { card.x(), card.y(), card.width(), ModuleCard.HEADER_HEIGHT });
    }

    public float[] configFieldBounds() {
        return toScreen(configCard.fieldBounds());
    }

    public float @Nullable [] configRowBounds(String name) {
        if (!currentPage().isSettings() || !search.isEmpty()) return null;
        float[] row = configCard.rowBounds(name);
        return row == null ? null : toScreen(row);
    }

    public float configDeleteX() {
        return transform.transformPosition(configCard.deleteX(), 0, new Vector2f()).x;
    }

    private float[] toScreen(float[] bounds) {
        Vector2f min = transform.transformPosition(bounds[0], bounds[1], new Vector2f());
        Vector2f max = transform.transformPosition(bounds[0] + bounds[2], bounds[1] + bounds[3], new Vector2f());
        return new float[] { min.x, min.y, max.x - min.x, max.y - min.y };
    }

    private Vector2f toLocal(double x, double y) {
        return inverse.transformPosition((float) x, (float) y, new Vector2f());
    }

    private boolean onSettingsPage() {
        return currentPage().isSettings() && search.isEmpty();
    }

    private boolean onScriptsPage() {
        return currentPage().kind() == Kind.SCRIPTS;
    }

    private List<ModuleCard> scriptCards(String query) {
        long now = System.currentTimeMillis();
        if (now - scriptNamesAt > 1000) {
            scriptNamesAt = now;
            try {
                scriptNames = dev.scripting.ScriptManager.get().names();
            } catch (Throwable e) {
                scriptNames = new ArrayList<>();
            }
        }
        String q = query.toLowerCase(Locale.ROOT);
        List<ModuleCard> out = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (String name : scriptNames) {
            boolean scriptMatches = name.toLowerCase(Locale.ROOT).contains(q);
            List<ModuleCard> own = new ArrayList<>();
            for (Module m : Ruhtles.MODULES.getAll()) {
                if (!(m instanceof dev.scripting.ScriptModule sm) || !sm.script.equals(name)) continue;
                ModuleCard card = cardFor(m);
                card.script = name;
                card.editScript = n -> scriptEditor.openFrom(n, card.boundsX(), card.boundsY(), card.boundsWidth(), card.height());
                card.notifier = this;
                card.openModule = this::openModule;
                if (scriptMatches || m.name.toLowerCase(Locale.ROOT).contains(q)) own.add(card);
            }
            if (!own.isEmpty()) {
                out.addAll(own);
                continue;
            }
            boolean hasModules = false;
            for (Module m : Ruhtles.MODULES.getAll()) if (m instanceof dev.scripting.ScriptModule sm && sm.script.equals(name)) hasModules = true;
            if (hasModules || !scriptMatches) continue;
            dev.scripting.ScriptManager.ScriptResult result = null;
            try {
                result = dev.scripting.ScriptManager.get().result(name);
            } catch (Throwable ignored) {
            }
            dev.scripting.ScriptManager.Status status = result == null ? dev.scripting.ScriptManager.Status.NOT_LOADED : result.status();
            String description = switch (status) {
                case ERROR -> result.diagnostics().isEmpty() ? Lang.tr("The script has errors") : Lang.tr("Error") + ": " + result.diagnostics().getFirst().message().replace('\n', ' ');
                case COMPILING -> Lang.tr("Compiling…");
                case OK -> Lang.tr("Loaded, defines no modules");
                case NOT_LOADED -> Lang.tr("Not loaded");
            };
            String key = name + "\u0000" + description;
            used.add(key);
            ModuleCard card = scriptPlaceholders.computeIfAbsent(key, k -> new ModuleCard(new Module(name, description, Category.MISC) {
                @Override
                public void setEnabled(boolean enabled) {
                    scriptEditor.open(name);
                }
            }));
            card.script = name;
            card.editScript = n -> scriptEditor.openFrom(n, card.boundsX(), card.boundsY(), card.boundsWidth(), card.height());
            card.notifier = this;
            out.add(card);
        }
        scriptPlaceholders.keySet().retainAll(used);
        return out;
    }

    private void createScript() {
        dev.scripting.ScriptManager manager = dev.scripting.ScriptManager.get();
        List<String> names = manager.names();
        String name = "Script";
        for (int i = 2; names.contains(name); i++) name = "Script " + i;
        if (manager.create(name)) {
            scriptNamesAt = 0;
            scriptEditor.open(name);
        } else {
            notify(Lang.tr("Could not create a script"), true);
        }
    }

    private boolean onCosmeticsPage() {
        return currentPage().custom();
    }

    private boolean searchingModules() {
        return !search.isEmpty() && !currentPage().custom() && !onScriptsPage();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closing) return true;
        Vector2f position = toLocal(event.x(), event.y());
        float mx = position.x;
        float my = position.y;
        int button = event.button();
        if (scriptConsole.covers(mx, my)) {
            if (popover != null) close();
            scriptConsole.mouseClicked(mx, my, button);
            return true;
        }
        if (scriptEditor.visible()) {
            if (popover != null && popover.mouseClicked(mx, my, button)) return true;
            close();
            if (scriptEditor.covers(mx, my)) {
                if (scriptEditor.isOpen()) scriptEditor.mouseClicked(mx, my, button);
                return true;
            }
            scriptEditor.close();
            if (scriptEditor.isOpen()) return true;
        }

        if (button != InputConstants.MOUSE_BUTTON_LEFT && button != InputConstants.MOUSE_BUTTON_RIGHT) {
            int bound = dev.core.module.setting.KeybindSetting.mouse(button);
            for (ModuleCard card : cards.values()) {
                if (card.isCapturingKeys()) {
                    card.keyPressed(bound);
                    return true;
                }
            }
            if (popover instanceof SettingsPopover panel && panel.isCapturingKeys()) {
                panel.keyPressed(bound);
                return true;
            }
        }

        if (overview || overviewShown.get() > 0.05f) {
            if (!overview) return true;
            for (int card = 0; card < 5; card++) {
                float[] rect = cardRects[card];
                if (Math.abs(mx - rect[0]) < rect[2] && Math.abs(my - rect[1]) < rect[3]) {
                    openCard(card);
                    return true;
                }
            }
            openCard(currentCard());
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_4 && !inMusic() && !inRecorder() && !inBrowser() && !inBots() && !gesturing && previousPage >= 0 && previousPage < pages.size()) {
            select(previousPage);
            return true;
        }

        if ((inBrowser() || inBots()) && !gesturing) {
            int result = inBrowser() ? browser.mouseClicked(context, mx, my, button) : bots.mouseClicked(context, mx, my, button);
            switch (result) {
                case BrowserPanel.BACK -> setVertical(0);
                case BrowserPanel.DRAG -> startDrag(mx, my, button);
                case BrowserPanel.NONE -> {
                    browser.cancelInput();
                    bots.cancelInput();
                    if (button == InputConstants.MOUSE_BUTTON_LEFT) startGesture(mx);
                }
                default -> {
                }
            }
            return true;
        }

        if (inRecorder() && !gesturing) {
            switch (recorder.mouseClicked(context, mx, my, button)) {
                case RecorderPanel.BACK -> setSide(0);
                case RecorderPanel.DRAG -> startDrag(mx, my, button);
                case RecorderPanel.NONE -> {
                    recorder.cancelInput();
                    if (button == InputConstants.MOUSE_BUTTON_LEFT) startGesture(mx);
                }
                default -> {
                }
            }
            return true;
        }

        if (inMusic() || gesturing) {
            if (gesturing) return true;
            switch (music.mouseClicked(context, mx, my, button)) {
                case MusicPanel.BACK -> setMusic(false);
                case MusicPanel.DRAG -> startDrag(mx, my, button);
                case MusicPanel.NONE -> {
                    if (button == InputConstants.MOUSE_BUTTON_LEFT) startGesture(mx);
                }
                default -> {
                }
            }
            return true;
        }

        if (tutorialClicked(mx, my)) return true;

        if (onSettingsPage()) configCard.clickedAnywhere(mx, my);
        for (ModuleCard card : cards.values()) card.clickedAnywhere(mx, my);
        boolean overSearch = mx >= windowX + sidebarWidth + SEARCH_X && mx < windowX + sidebarWidth + SEARCH_X + SEARCH_WIDTH
            && my >= windowY + SEARCH_Y && my < windowY + SEARCH_Y + SEARCH_HEIGHT;
        if (overSearch && !searchFocused) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SEARCH);
        searchFocused = overSearch;

        if (popover != null) {
            if (popover.mouseClicked(mx, my, button)) return true;
            close();
            return true;
        }

        if (mx < windowX || mx >= windowX + windowWidth() || my < windowY || my >= windowY + WINDOW_HEIGHT) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) startGesture(mx);
            return true;
        }

        float[] handle = handleCenter();
        if (Math.hypot(mx - handle[0], my - handle[1]) <= HANDLE_RADIUS + 3) {
            toggleSidebar();
            handlePop.kick(10);
            handleRipple.set(1);
            particles.burst(handle[0], handle[1], 5, Particles.Kind.SPARKLE, theme.accent, 35);
            return true;
        }

        if (mx < windowX + sidebarWidth) {
            if (mx >= windowX + 10 && mx < windowX + sidebarWidth - 10 && my >= windowY + 12 && my < windowY + 54) {
                toggleSidebar();
                return true;
            }
            for (int i = 0; i < sidebar.size(); i++) {
                float iconCenter = windowY + iconY(i);
                if (my >= iconCenter - iconHalf() && my < iconCenter + iconHalf()) {
                    selectSlot(i);
                    return true;
                }
            }

            float avatarX = windowX + ICON_X;
            float avatarY = windowY + AVATAR_Y;
            boolean avatarRow = GuiPrefs.sidebarExpanded() && Math.abs(my - avatarY) <= AVATAR_RADIUS + 4;
            if (avatarRow || Math.hypot(mx - avatarX, my - avatarY) <= AVATAR_RADIUS + 2) {
                avatarSpin.kick(14);
                select(pageOf(Kind.SETTINGS));
                particles.burst(avatarX, avatarY - 4, 8, Particles.Kind.HEART, theme.accent, 60);
                particles.burst(avatarX, avatarY - 4, 6, Particles.Kind.SPARKLE, theme.accent, 50);
                return true;
            }

            startDrag(mx, my, button);
            return true;
        }

        if (overConsoleButton(mx, my)) {
            scriptConsole.toggle();
            return true;
        }
        if (overFolderButton(mx, my)) {
            try {
                com.mojang.blaze3d.Blaze3D.openPath(dev.scripting.ScriptManager.get().dir());
            } catch (Throwable e) {
                notify(Lang.tr("Could not open the folder"), true);
            }
            return true;
        }
        if (overFilter(mx, my)) {
            if (onScriptsPage()) createScript();
            else toggleFilter();
            return true;
        }
        if (overFold(mx, my)) {
            if (onScriptsPage()) {
                dev.scripting.ScriptManager.get().reloadAll();
                notify(Lang.tr("Reloading every script"), false);
            } else toggleFold();
            return true;
        }
        if (overListTabs(mx, my)) {
            boolean left = mx < windowX + sidebarWidth + listTabsX() + LIST_TABS_WIDTH / 2;
            select(pageOf(left ? Kind.FAVORITES : Kind.RECENT));
            return true;
        }

        if (overSearch) {
            if (!search.isEmpty() && mx >= windowX + sidebarWidth + SEARCH_X + SEARCH_WIDTH - 28) {
                search = "";
                scrollTarget = 0;
            }
            searchWiggle.kick(6);
            return true;
        }

        if (my < windowY + CONTENT_TOP - 6) {
            startDrag(mx, my, button);
            return true;
        }

        if (onSettingsPage()) {
            if (configCard.mouseClicked(mx, my, button)) return true;
            if (themeCard.mouseClicked(mx, my, button)) return true;
            if (showsRotations() && rotationCard.mouseClicked(mx, my, button)) return true;
            ModuleCard soundsCard = soundsCard();
            if (soundsCard != null && soundsCard.mouseClicked(mx, my, button)) return true;
            ModuleCard performanceCard = performanceCard();
            if (performanceCard != null && performanceCard.mouseClicked(mx, my, button)) return true;
            return true;
        }

        if (onCosmeticsPage()) {
            if (currentPage().skins()) skinsPage.mouseClicked(context, mx, my, button);
            else cosmeticsPage.mouseClicked(context, mx, my, button);
            return true;
        }

        for (ModuleCard card : shown) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT && card.isHeaderBody(mx, my)) {
                pressCard = card;
                pressX = mx;
                pressY = my;
                card.pressHeader();
                return true;
            }
            boolean favorite = GuiPrefs.isFavorite(card.module);
            if (card.mouseClicked(mx, my, button)) {
                if (favorite && !GuiPrefs.isFavorite(card.module) && currentPage().kind() == Kind.FAVORITES && search.isEmpty()) {
                    notify(Lang.format("%s left your favorites, its star brings it back", card.module.name), false);
                }
                return true;
            }
        }

        return true;
    }

    private void startDrag(float mx, float my, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;
        dragging = true;
        dragX = mx - windowX;
        dragY = my - windowY;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        Vector2f position = toLocal(event.x(), event.y());
        recorder.mouseReleased(position.x, position.y, event.button());
        music.mouseReleased();
        if (inBrowser()) browser.mouseReleased(position.x, position.y, event.button());
        if (inBots()) bots.mouseReleased(position.x, position.y, event.button());
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
            if (gesturing) endGesture();
            if (dragCard != null) {
                dropCard();
            } else if (pressCard != null) {
                if (pressCard.isHeaderBody(position.x, position.y)) pressCard.clickHeader();
            }
            pressCard = null;
        }
        if (popover != null) popover.mouseReleased(position.x, position.y, event.button());
        for (ModuleCard card : cards.values()) card.mouseReleased(position.x, position.y, event.button());
        configCard.mouseReleased(position.x, position.y, event.button());
        themeCard.mouseReleased(position.x, position.y, event.button());
        rotationCard.mouseReleased(position.x, position.y, event.button());
        cosmeticsPage.mouseReleased();
        skinsPage.mouseReleased();
        scriptEditor.mouseReleased();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (closing || overview) return true;
        if (scriptConsole.visible()) {
            Vector2f at = toLocal(x, y);
            if (scriptConsole.mouseScrolled(at.x, at.y, scrollY)) return true;
        }
        if (scriptEditor.visible()) {
            Vector2f at = toLocal(x, y);
            if (scriptEditor.covers(at.x, at.y)) {
                scriptEditor.mouseScrolled(at.x, at.y, scrollY);
                return true;
            }
        }
        if (popover != null) {
            Vector2f at = toLocal(x, y);
            if (popover.mouseScrolled(at.x, at.y, scrollY)) return true;
        }
        if (popover != null) {
            close();
            return true;
        }

        Vector2f position = toLocal(x, y);
        if (inMusic()) {
            music.mouseScrolled(position.x, position.y, scrollY);
            return true;
        }
        if (inRecorder()) {
            recorder.mouseScrolled(position.x, position.y, scrollY);
            return true;
        }
        if (inBrowser()) {
            browser.mouseScrolled(position.x, position.y, scrollY);
            return true;
        }
        if (inBots()) {
            bots.mouseScrolled(position.x, position.y, scrollY);
            return true;
        }
        if (position.x < windowX || position.x >= windowX + windowWidth() || position.y < windowY || position.y >= windowY + WINDOW_HEIGHT) return true;

        if (position.x < windowX + sidebarWidth) {
            int slot = slotOf(page);
            if (slot < 0) slot = sidebar.size();
            int next = Math.clamp(slot + (scrollY < 0 ? 1 : -1), 0, sidebar.size());
            if (next == sidebar.size()) select(pageOf(Kind.SETTINGS));
            else if (next != slotOf(page)) select(sidebar.get(next));
            return true;
        }

        if (onCosmeticsPage() && (currentPage().skins() ? skinsPage.mouseScrolled(position.x, position.y, scrollY)
            : cosmeticsPage.mouseScrolled(position.x, position.y, scrollY))) return true;
        for (ModuleCard card : shown) {
            if (card.mouseScrolled(position.x, position.y, scrollY)) return true;
        }
        if (onSettingsPage() && themeCard.mouseScrolled(position.x, position.y, scrollY)) return true;
        ModuleCard soundsCard = soundsCard();
        if (onSettingsPage() && soundsCard != null && soundsCard.mouseScrolled(position.x, position.y, scrollY)) return true;
        ModuleCard performanceCard = performanceCard();
        if (onSettingsPage() && performanceCard != null && performanceCard.mouseScrolled(position.x, position.y, scrollY)) return true;

        scrollTarget -= (float) scrollY * 36;
        dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SCROLL, 0.5f);
        return true;
    }

    private static boolean isCtrlAlt(KeyEvent event) {
        int key = event.key();
        boolean ctrlKey = key == InputConstants.KEY_LCONTROL || key == InputConstants.KEY_RCONTROL;
        boolean altKey = key == InputConstants.KEY_LALT || key == InputConstants.KEY_RALT;
        return ctrlKey && event.hasAltDown() || altKey && event.hasControlDown();
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (inBrowser()) browser.keyReleased(event.key());
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closing) return true;
        int key = event.key();
        if (scriptEditor.visible()) {
            scriptEditor.keyPressed(key, event.hasControlDownWithQuirk(), event.hasShiftDown());
            return true;
        }
        if (isCtrlAlt(event)) {
            toggleOverview();
            return true;
        }
        if (overview) {
            if (key == InputConstants.KEY_ESCAPE) openCard(currentCard());
            return true;
        }
        boolean control = event.hasControlDownWithQuirk();

        if (control && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)
                && !(inBrowser() && browser.capturesKeys()) && !(inBots() && bots.capturesKeys()) && !(inRecorder() && recorder.capturesKeys())
                && !searchFocused && !scriptEditor.visible()) {
            moveWindow(key);
            return true;
        }

        if (inBrowser() || inBots()) {
            boolean captured = inBrowser() ? browser.capturesKeys() : bots.capturesKeys();
            if (inBrowser() ? browser.keyPressed(key, control) : bots.keyPressed(key, control)) return true;
            if (!captured && (key == InputConstants.KEY_BACKSPACE || key == (inBrowser() ? InputConstants.KEY_DOWN : InputConstants.KEY_UP))) setVertical(0);
            else if (key == InputConstants.KEY_ESCAPE || module.bind.matches(key) && !justOpened && !captured) requestClose();
            return true;
        }
        if (inRecorder()) {
            if (recorder.keyPressed(key, control)) return true;
            if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_BACKSPACE) setSide(0);
            else if (key == InputConstants.KEY_ESCAPE || module.bind.matches(key) && !justOpened && !recorder.capturesKeys()) requestClose();
            return true;
        }
        if (inMusic()) {
            if (music.keyPressed(key, control)) return true;
            if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_BACKSPACE) setMusic(false);
            else if (key == InputConstants.KEY_ESCAPE || module.bind.matches(key) && !justOpened && !music.capturesKeys()) requestClose();
            return true;
        }

        if (tutorialStep >= 0 && key == InputConstants.KEY_ESCAPE) {
            finishTutorial();
            return true;
        }

        if (onSettingsPage() && configCard.isCapturingKeys()) {
            configCard.keyPressed(key, control);
            return true;
        }

        for (ModuleCard card : cards.values()) {
            if (card.isCapturingKeys()) {
                card.keyPressed(key);
                return true;
            }
        }
        if (popover instanceof SettingsPopover panel && panel.isCapturingKeys()) {
            panel.keyPressed(key);
            return true;
        }
        if (popover instanceof PresetsPopover presets && presets.isCapturingKeys()) {
            presets.keyPressed(key, control);
            return true;
        }
        if (popover instanceof TextPromptPopover prompt) {
            prompt.keyPressed(key, control);
            return true;
        }

        if (control && key == InputConstants.KEY_F) {
            if (!searchFocused) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.SEARCH);
            searchFocused = true;
            searchWiggle.kick(6);
            return true;
        }
        if (control && key == InputConstants.KEY_B) {
            toggleSidebar();
            return true;
        }
        int number = Keys.digit(key);
        if (!searchFocused && !control && !module.bind.matches(key) && number >= 0) {
            if (number == 0) select(pageOf(Kind.SETTINGS));
            else if (number <= sidebar.size()) selectSlot(number - 1);
            return true;
        }

        if (key == InputConstants.KEY_ESCAPE) {
            if (popover != null) close();
            else if (!search.isEmpty()) {
                search = "";
                searchFocused = false;
            } else if (searchFocused) searchFocused = false;
            else requestClose();
        } else if (key == InputConstants.KEY_BACKSPACE && !search.isEmpty()) {
            search = control ? "" : search.substring(0, search.offsetByCodePoints(search.length(), -1));
            searchWiggle.kick(-3);
            scrollTarget = 0;
        } else if (module.bind.matches(key) && !justOpened && !searchFocused) {
            requestClose();
        }

        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (closing || !event.isAllowedChatCharacter()) return true;
        if (overview) return true;
        if (scriptEditor.visible()) {
            scriptEditor.charTyped(event.codepoint());
            return true;
        }
        if (inBrowser()) {
            browser.charTyped(event.codepoint());
            return true;
        }
        if (inBots()) {
            bots.charTyped(event.codepoint());
            return true;
        }
        if (inRecorder()) return true;
        if (inMusic()) {
            music.charTyped(event.codepoint());
            return true;
        }

        if (onSettingsPage() && configCard.isCapturingKeys()) {
            configCard.charTyped(event.codepoint());
            return true;
        }

        for (ModuleCard card : cards.values()) {
            if (card.isCapturingKeys()) {
                card.charTyped(event.codepoint());
                return true;
            }
        }
        if (popover instanceof SettingsPopover panel && panel.isCapturingKeys()) {
            panel.charTyped(event.codepoint());
            return true;
        }
        if (popover instanceof PresetsPopover presets && presets.isCapturingKeys()) {
            presets.charTyped(event.codepoint());
            return true;
        }
        if (popover instanceof TextPromptPopover prompt) {
            prompt.charTyped(event.codepoint());
            return true;
        }

        if (!searchFocused) return true;
        if (search.codePointCount(0, search.length()) < MAX_SEARCH_LENGTH) {
            if (search.isEmpty()) close();
            search += event.codepointAsString();
            searchWiggle.kick(4);
            scrollTarget = 0;
        }
        return true;
    }
}
