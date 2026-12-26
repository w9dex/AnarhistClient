package dev.ui.clickgui;

import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.GuiPrefs;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Notifier;
import dev.ui.kit.Particles;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ui.kit.component.Component;
import dev.ui.kit.component.Components;
import dev.core.module.Module;
import dev.core.module.setting.Setting;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;

import java.util.ArrayList;
import java.util.List;

public final class ModuleCard {
    public static final float HEADER_HEIGHT = 40;
    static final float PADDING = 13;
    private static final float SWITCH_WIDTH = 28;
    private static final float SWITCH_HEIGHT = 16;
    private static final float SWITCH_Y = 18.5f;
    private static final float KNOB_RADIUS = 6;
    private static final float RADIUS = 10;

    private static final java.util.Map<String, List<String>> RELATED = java.util.Map.ofEntries(
        java.util.Map.entry("DynamicLights", List.of("Bloom", "CritLightning")),
        java.util.Map.entry("Bloom", List.of("DynamicLights", "CritLightning")),
        java.util.Map.entry("CritLightning", List.of("DynamicLights", "Bloom")),
        java.util.Map.entry("NightSky", List.of("SSR")),
        java.util.Map.entry("Caustics", List.of("SSR")),
        java.util.Map.entry("SSR", List.of("NightSky", "Caustics", "SSAO")),
        java.util.Map.entry("SSAO", List.of("SSR")),
        java.util.Map.entry("Afterimage", List.of("MotionBlur")),
        java.util.Map.entry("MotionBlur", List.of("Afterimage")),
        java.util.Map.entry("VolumetricLight", List.of("AtmosphericFog")),
        java.util.Map.entry("AtmosphericFog", List.of("VolumetricLight")));
    private static final float RELATED_HEIGHT = 22;

    public final Module module;
    java.util.function.Consumer<Module> openModule = module -> { };
    Notifier notifier = (message, error) -> { };
    /** The script this card belongs to (Scripts page), or null; the card then shows an Edit button. */
    @org.jspecify.annotations.Nullable String script;
    java.util.function.Consumer<String> editScript = name -> { };
    private final Animation editHover = new Animation(0);
    private float editX;
    private float editY;
    private float editWidth;


    private static @org.jspecify.annotations.Nullable Module copiedFrom;
    private static com.google.gson.@org.jspecify.annotations.Nullable JsonObject copied;

    private static final float CHEVRON_SPACE = 18;
    private final Animation chevronShown = new Animation(0);
    private final Animation chevronHover = new Animation(0);
    private float chevronX;
    private float chevronY;
    private final List<Module> related = new ArrayList<>();
    private final List<Animation> relatedHovers = new ArrayList<>();
    private final float[] relatedBounds;
    private final List<Component<?>> components = new ArrayList<>();
    private final List<Animation> visibility = new ArrayList<>();
    private final Animation toggle;
    private final Animation hover = new Animation(0);
    private final Animation expand = new Animation(0);
    private final Spring knobStretch = new Spring(0);
    private final Spring press = new Spring(0);
    private final Animation shine = new Animation(1);
    private final Animation ripple = new Animation(1);
    private final Animation starShown = new Animation(0);
    private final Animation starHover = new Animation(0);
    private final Spring starPop = new Spring(0);
    private float starX;
    private float starY;
    private boolean starBurst;
    private final Animation faded = new Animation(0);
    private boolean fadedTarget;
    private boolean expanded = false;
    private boolean wasEnabled;
    private boolean wasHovered;
    private boolean burst;

    private float x;
    private float y;
    private float width;
    final Animation slotX = new Animation(Float.NaN);
    final Animation slotY = new Animation(Float.NaN);

    ModuleCard(Module module) {
        this.module = module;
        toggle = new Animation(module.isEnabled() ? 1 : 0);
        wasEnabled = module.isEnabled();

        for (Setting<?> setting : module.getSettings()) {
            if (Components.supports(setting)) addComponent(setting);
        }
        for (String name : RELATED.getOrDefault(module.name, List.of())) {
            Module other = dev.boot.Ruhtles.MODULES.byName(name);
            if (other != null) {
                related.add(other);
                relatedHovers.add(new Animation(0));
            }
        }
        relatedBounds = new float[related.size() * 4];
    }

    private List<Module> shownRelated() {
        List<Module> list = new ArrayList<>();
        for (Module other : related) {
            if (dev.boot.Ruhtles.MODULES.available(other)) list.add(other);
        }
        return list;
    }

    void highlight() {
        shine.set(0);
        press.kick(4);
    }

    private void addComponent(Setting<?> setting) {
        components.add(Components.create(setting));
        visibility.add(new Animation(setting.isVisible() ? 1 : 0));
    }

    boolean isExpanded() {
        return expanded;
    }

    void setExpanded(boolean expanded) {
        if (expanded && !expandable()) expanded = false;
        if (this.expanded == expanded) return;
        this.expanded = expanded;
        dev.features.visuals.world.Sounds.ui(expanded ? dev.game.ClientSounds.Sound.PANEL_EXPAND : dev.game.ClientSounds.Sound.PANEL_COLLAPSE);
        press.kick(2);
    }

    void setFaded(boolean faded) {
        fadedTarget = faded;
    }

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    float width() {
        return width;
    }

    private static float spacing(Component.Kind previous, Component.Kind current) {
        if (current != Component.Kind.CHECK) return previous == Component.Kind.CHECK && current == Component.Kind.SLIDER ? 2 : 0;
        if (previous == null) return 4;
        return previous == Component.Kind.INLINE ? 0 : 8;
    }

    private float settingsHeight() {
        float height = 0;
        Component.Kind previous = null;
        for (int i = 0; i < components.size(); i++) {
            float shown = Animation.easeInOutCubic(visibility.get(i).get());
            if (shown <= 0) continue;
            Component<?> component = components.get(i);
            height += (spacing(previous, component.kind()) + component.height()) * shown;
            previous = component.kind();
        }
        if (!shownRelated().isEmpty()) height += RELATED_HEIGHT;
        return height;
    }

    float boundsX() {
        return x;
    }

    float boundsY() {
        return y;
    }

    float boundsWidth() {
        return width;
    }

    float height() {
        float open = Animation.easeInOutCubic(expand.get());
        return HEADER_HEIGHT + PADDING + (open > 0 ? (descriptionExtra() + settingsHeight()) * open : 0);
    }

    private static final float DESCRIPTION_LINE = Theme.DESCRIPTION_SIZE * 1.5f;
    private List<String> descriptionLines = List.of();
    private String descriptionKey = "";
    private float descriptionFirstWidth = 120;

    private List<String> descriptionLines() {
        if (module.description.isEmpty() || width <= 0) return List.of();
        String text = Lang.tr(module.description);
        String key = text + '|' + (int) descriptionFirstWidth + '|' + (int) width + '|' + Lang.version();
        if (!key.equals(descriptionKey)) {
            descriptionKey = key;
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                float limit = lines.isEmpty() ? descriptionFirstWidth : width - PADDING * 2;
                String tried = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && Theme.REGULAR.width(tried, Theme.DESCRIPTION_SIZE) > limit) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(tried);
                }
            }
            if (!line.isEmpty()) lines.add(line.toString());
            descriptionLines = lines;
        }
        return descriptionLines;
    }

    private float descriptionExtra() {
        int count = descriptionLines().size();
        return count <= 1 ? 0 : (count - 1) * DESCRIPTION_LINE + 4;
    }

    void prepare(GuiContext context) {
        context.animate(expand, expanded ? 1 : 0, 0.8f);
        for (int i = 0; i < components.size(); i++) {
            context.animate(visibility.get(i), components.get(i).setting().isVisible() ? 1 : 0, 0.9f);
        }
    }

    void skip(float x, float y, float width) {
        layout(x, y, width);
        boolean enabled = module.isEnabled();
        wasEnabled = enabled;
        burst = false;
        toggle.set(enabled ? 1 : 0);
        hover.set(0);
        faded.set(fadedTarget ? 1 : 0);
        shine.set(1);
        ripple.set(1);
        press.set(0);
        knobStretch.set(0);
        starHover.set(0);
        chevronHover.set(0);
        editHover.set(0);
    }

    void layout(float x, float y, float width) {
        this.x = x;
        this.y = y;
        this.width = width;
        flushPendingToggle();
    }

    void render(GuiContext context, float x, float y, float width, float appear) {
        layout(x, y, width);
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        float height = height();

        if (expanded && !expandable()) expanded = false;
        boolean enabled = module.isEnabled();
        if (enabled != wasEnabled) {
            wasEnabled = enabled;
            knobStretch.kick(enabled ? 9 : -9);
            ripple.set(0);
            if (enabled) {
                shine.set(0);
                burst = true;
            }
        }

        boolean hoveredHeader = context.isHovered(x, y, width, HEADER_HEIGHT);
        boolean hoveredCard = context.isHovered(x, y, width, height);
        if (hoveredCard && !wasHovered) dev.features.visuals.world.Sounds.ui(dev.game.ClientSounds.Sound.HOVER, 0.35f);
        wasHovered = hoveredCard;
        float on = context.animate(toggle, enabled ? 1 : 0, 1.1f);
        float hovered = context.animate(hover, hoveredCard ? 1 : 0, 1.2f);
        float pressed = context.spring(press, 0, 500, 22);

        float eased = Animation.easeOutBack(appear);
        float lift = (1 - eased) * 18;
        float scale = 0.94f + 0.06f * Animation.easeOutCubic(appear) - pressed * 0.012f;
        r.push();
        r.translate(x + width / 2, y + height / 2 + lift);
        r.scale(scale, scale);
        r.rotate((1 - Animation.easeOutCubic(appear)) * 2.5f, 0, 0);
        r.translate(-(x + width / 2), -(y + height / 2));
        float dim = context.animate(faded, fadedTarget ? 1 : 0, 0.9f);
        r.pushAlpha(Animation.clamp01(appear * 1.6f) * (1 - 0.55f * dim));

        r.rect(x, y, width, height, RADIUS, Theme.CARD);
        if (on > 0.01f) {
                int clear = Color.withAlpha(theme.accent, 0);
                r.gradient(x, y, width, height, RADIUS, clear, Color.withAlpha(theme.accent, 0.13f * on), clear, clear);
            }
        drawShine(context, r, height);

        renderHeader(context, r, theme, on, hoveredHeader);

        float open = Animation.easeInOutCubic(expand.get());
        if (open > 0.001f) renderSettings(context, r, open);

        r.popAlpha();
        r.pop();
    }

    private void drawShine(GuiContext context, Renderer2D r, float height) {
        float progress = context.animate(shine, 1, 0.22f);
        if (progress >= 0.999f) return;

        float t = Animation.easeInOutCubic(progress);
        float bandX = x - 60 + (width + 120) * t;
        float alpha = (float) Math.sin(Math.PI * t) * 0.09f;
        r.pushClip(x + 1, y + 1, width - 2, height - 2, RADIUS - 1);
        r.push();
        r.rotate(18, bandX, y + height / 2);
        r.horizontalGradient(bandX - 30, y - 40, 30, height + 80, 0, 0x00FFFFFF, Color.withAlpha(Color.WHITE, alpha));
        r.horizontalGradient(bandX, y - 40, 30, height + 80, 0, Color.withAlpha(Color.WHITE, alpha), 0x00FFFFFF);
        r.pop();
        r.popClip();
    }

    private void renderHeader(GuiContext context, Renderer2D r, Theme theme, float on, boolean hoveredHeader) {
        if (hoveredHeader && theme.descriptions && context.tooltipTitle == null) {
            context.tooltip(module.name, Lang.tr("Left click toggles, drag to move it, right click opens the menu"));
        }

        float textX = x + PADDING;
        float switchX = x + width - PADDING - SWITCH_WIDTH;
        float nameBaseline = y + 15.8f + Theme.CAP_HEIGHT * Theme.NAME_SIZE;
        if (script != null) {
            renderScriptHeader(context, r, theme, on, hoveredHeader, textX, switchX, nameBaseline);
            return;
        }
        r.text(Theme.MEDIUM, module.name, textX, Theme.baseline(Theme.MEDIUM, Theme.NAME_SIZE, nameBaseline), Theme.NAME_SIZE, Theme.TEXT);
        drawStar(context, r, theme, textX + Theme.MEDIUM.width(module.name, Theme.NAME_SIZE) + 8, nameBaseline - Theme.CAP_HEIGHT * Theme.NAME_SIZE / 2, hoveredHeader);

        if (!module.description.isEmpty()) {
            String key = module.bind.isBound() ? module.bind.keyName() : Lang.tr("None");
            float available = switchX - 8 - (Theme.MEDIUM.width(key, Theme.LABEL_SIZE - 1) + 14) - CHEVRON_SPACE - textX - 8;
            descriptionFirstWidth = available;
            String full = Lang.tr(module.description);
            String description = Theme.REGULAR.trim(full, Theme.DESCRIPTION_SIZE, available);
            boolean cut = description.length() < full.length();
            if (cut) description = description.stripTrailing() + "…";
            float descriptionBaseline = y + 30.5f + Theme.CAP_HEIGHT * Theme.DESCRIPTION_SIZE;
            float open = Animation.easeInOutCubic(expand.get());
            List<String> lines = descriptionLines();
            if (!cut || lines.size() <= 1 || open <= 0.001f) {
                r.text(Theme.REGULAR, description, textX, Theme.baseline(Theme.REGULAR, Theme.DESCRIPTION_SIZE, descriptionBaseline), Theme.DESCRIPTION_SIZE, Theme.MUTED);
            } else {
                if (open < 0.999f) {
                    r.pushAlpha(1 - open);
                    r.text(Theme.REGULAR, description, textX, Theme.baseline(Theme.REGULAR, Theme.DESCRIPTION_SIZE, descriptionBaseline), Theme.DESCRIPTION_SIZE, Theme.MUTED);
                    r.popAlpha();
                }
                r.pushClip(x, y, width, HEADER_HEIGHT + descriptionExtra() * open);
                for (int i = 0; i < lines.size(); i++) {
                    float lineIn = Animation.clamp01(open * 1.6f - i * 0.12f);
                    if (lineIn <= 0.001f) continue;
                    float lineBaseline = descriptionBaseline + i * DESCRIPTION_LINE + (1 - Animation.easeOutCubic(lineIn)) * 4;
                    r.pushAlpha(lineIn);
                    r.text(Theme.REGULAR, lines.get(i), textX, Theme.baseline(Theme.REGULAR, Theme.DESCRIPTION_SIZE, lineBaseline), Theme.DESCRIPTION_SIZE, Theme.MUTED);
                    r.popAlpha();
                }
                r.popClip();
            }
        }

        drawBindChip(context, r, switchX);
        drawChevron(context, r, hoveredHeader);
        drawSwitch(context, r, theme, switchX, y + SWITCH_Y, on, hoveredHeader);
    }

    private void drawStar(GuiContext context, Renderer2D r, Theme theme, float centerX, float centerY, boolean hoveredHeader) {
        starX = centerX;
        starY = centerY;
        boolean favorite = GuiPrefs.isFavorite(module);
        boolean over = overStar(context.mouseX, context.mouseY) && context.hoverAllowed;
        if (over) context.tooltip(Lang.tr(favorite ? "Unfavorite" : "Favorite"), Lang.tr(favorite ? "Takes it off the Favorites page" : "Pins it to the Favorites page"));
        float shown = context.animate(starShown, favorite ? 1 : hoveredHeader ? 0.45f : 0, 1.1f);
        float hover = context.animate(starHover, over ? 1 : 0, 1.4f);
        float pop = context.spring(starPop, 0, 420, 13);
        if (shown <= 0.01f) return;

        float size = 11 * (1 + hover * 0.12f + pop * 0.08f);
        r.push();
        r.rotate(pop * 9, centerX, centerY);
        float outline = favorite ? 1 - shown : Math.min(1, shown + hover * 0.4f);
        if (outline > 0.01f) r.icon(dev.gfx.canvas.font.IconFont.STAR, centerX, centerY, size, Color.withAlpha(Color.WHITE, outline));
        if (favorite) r.icon(dev.gfx.canvas.font.IconFont.STAR_FILLED, centerX, centerY, size, Color.withAlpha(theme.accent, shown));
        r.pop();
        if (starBurst) {
            starBurst = false;
            context.particles.burst(centerX, centerY, 6, Particles.Kind.SPARKLE, theme.accent, 36);
        }
    }

    private void drawChevron(GuiContext context, Renderer2D r, boolean hoveredHeader) {
        chevronX = chipX - CHEVRON_SPACE / 2 - 2;
        chevronY = chipY + CHIP_HEIGHT / 2;
        if (!expandable()) return;
        boolean over = overChevron(context.mouseX, context.mouseY) && context.hoverAllowed;
        if (over) context.tooltip(Lang.tr(expanded ? "Hide settings" : "Show settings"), Lang.tr("Right click the card for more"));
        float shown = context.animate(chevronShown, hoveredHeader || expanded ? 1 : 0, 1.1f);
        float hover = context.animate(chevronHover, over ? 1 : 0, 1.4f);
        if (shown <= 0.01f) return;
        int color = Color.multiplyAlpha(Color.lerp(Theme.MUTED, Theme.TEXT, hover), shown);
        Icons.chevron(r, chevronX, chevronY, 7, Animation.easeInOutCubic(expand.get()), color);
    }


    /** Script card header: kt badge, name, "file.kts · status" line, hover-revealed edit button, bind and switch. */
    private void renderScriptHeader(GuiContext context, Renderer2D r, Theme theme, float on, boolean hoveredHeader, float textX, float switchX, float nameBaseline) {
        dev.scripting.ScriptManager.ScriptResult result = null;
        try {
            result = dev.scripting.ScriptManager.get().result(script);
        } catch (Throwable ignored) {
        }
        dev.scripting.ScriptManager.Status status = result == null ? dev.scripting.ScriptManager.Status.NOT_LOADED : result.status();
        int statusColor = switch (status) {
            case OK -> 0xFF5BD68A;
            case ERROR -> Theme.ERROR;
            case COMPILING -> 0xFFF2C46B;
            case NOT_LOADED -> 0x80FFFFFF;
        };
        drawBindChip(context, r, switchX);
        drawChevron(context, r, hoveredHeader);
        drawSwitch(context, r, theme, switchX, y + SWITCH_Y, on, hoveredHeader);

        float limit = chevronX - CHEVRON_SPACE / 2 - 6;
        float nameCenter = y + SWITCH_Y + SWITCH_HEIGHT / 2;
        float titleBaseline = Theme.baseline(Theme.MEDIUM, Theme.NAME_SIZE, nameBaseline);
        float statusBaseline = y + 30.5f + Theme.CAP_HEIGHT * Theme.DESCRIPTION_SIZE;
        float top = nameBaseline - Theme.CAP_HEIGHT * Theme.NAME_SIZE;
        float box = statusBaseline - top + 10;
        float boxY = (top + statusBaseline) / 2 - box / 2;
        editX = textX;
        editY = boxY;
        editWidth = box;
        boolean overBox = overEdit(context.mouseX, context.mouseY) && context.hoverAllowed;
        if (overBox) context.tooltip(Lang.tr("Edit"), Lang.tr("Opens the script in the editor, or double click the card"));
        float boxHover = context.animate(editHover, overBox ? 1 : 0, 1.6f);
        r.outline(textX, boxY, box, box, 5, 1, Color.lerp(0xFF2C2C33, 0xFF4A4A56, boxHover));
        float bcx = textX + box / 2;
        float bcy = boxY + box / 2;
        int glyphColor = Color.multiplyAlpha(theme.accent, 0.9f);
        if (boxHover < 0.99f) r.icon(dev.gfx.canvas.font.IconFont.FILE_CODE, bcx, bcy - boxHover * 3, box * 0.5f, Color.multiplyAlpha(glyphColor, 1 - boxHover));
        if (boxHover > 0.01f) r.icon(dev.gfx.canvas.font.IconFont.PENCIL, bcx, bcy + (1 - boxHover) * 3, box * 0.46f, Color.multiplyAlpha(Color.lerp(glyphColor, Theme.TEXT, 0.3f), boxHover));
        float nameX = textX + box + 8;
        String state = switch (status) {
            case OK -> Lang.tr("loaded");
            case ERROR -> {
                long errors = result.diagnostics().stream().filter(d -> "ERROR".equalsIgnoreCase(d.severity())).count();
                yield errors == 1 ? Lang.tr("1 error") : Lang.format("%d errors", errors);
            }
            case COMPILING -> Lang.tr("compiling");
            case NOT_LOADED -> Lang.tr("not loaded");
        };
        float extW = Theme.REGULAR.width(".kts", Theme.DESCRIPTION_SIZE + 1);
        String title = Theme.MEDIUM.trim(script, Theme.NAME_SIZE, Math.max(20, limit - nameX - extW - 22));
        if (title.length() < script.length()) title = title.stripTrailing() + "…";
        r.text(Theme.MEDIUM, title, nameX, titleBaseline, Theme.NAME_SIZE, Theme.TEXT);
        float after = nameX + Theme.MEDIUM.width(title, Theme.NAME_SIZE) + 1;
        float titleCenter = nameBaseline - Theme.CAP_HEIGHT * Theme.NAME_SIZE / 2;
        r.text(Theme.REGULAR, ".kts", after, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE + 1, titleCenter + 0.5f), Theme.DESCRIPTION_SIZE + 1, Theme.MUTED);
        int stateColor = status == dev.scripting.ScriptManager.Status.NOT_LOADED ? Theme.MUTED : statusColor;
        if (status == dev.scripting.ScriptManager.Status.COMPILING) stateColor = Color.multiplyAlpha(statusColor, 0.5f + 0.5f * (float) Math.sin(context.time * 7));
        String shownState = Theme.MEDIUM.trim(state, Theme.DESCRIPTION_SIZE, Math.max(10, limit - nameX));
        r.text(Theme.MEDIUM, shownState, nameX, Theme.baseline(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, statusBaseline), Theme.DESCRIPTION_SIZE, stateColor);
        drawStar(context, r, theme, Math.min(after + extW + 10, limit - 6), titleCenter, hoveredHeader);
        if (hoveredHeader && context.tooltipTitle == null && status == dev.scripting.ScriptManager.Status.ERROR && !result.diagnostics().isEmpty()) {
            context.tooltip(Lang.tr("Error"), result.diagnostics().getFirst().message());
        }
    }

    /** Cards without a visible setting have nothing to unfold. */
    boolean expandable() {
        if (components.isEmpty()) return false;
        for (Setting<?> setting : module.getSettings()) if (setting.isVisible()) return true;
        return false;
    }

    private boolean overEdit(float mouseX, float mouseY) {
        return script != null && editWidth > 0 && mouseX >= editX && mouseX < editX + editWidth && mouseY >= editY && mouseY < editY + editWidth;
    }

    private boolean overChevron(float mouseX, float mouseY) {
        return expandable() && Math.abs(mouseX - chevronX) <= CHEVRON_SPACE / 2 && Math.abs(mouseY - chevronY) <= CHIP_HEIGHT / 2 + 1;
    }

    boolean isHeaderBody(float mouseX, float mouseY) {
        return isOver(mouseX, mouseY) && mouseY < y + HEADER_HEIGHT && !overStar(mouseX, mouseY) && !overChip(mouseX, mouseY) && !overChevron(mouseX, mouseY) && !overEdit(mouseX, mouseY);
    }

    void pressHeader() {
        press.kick(3);
    }

    private static final long DOUBLE_CLICK_MS = 250;
    private long pendingToggleAt;

    /** Script cards wait a moment before toggling, so a double click opens the editor instead. */
    private void flushPendingToggle() {
        if (pendingToggleAt == 0 || System.currentTimeMillis() - pendingToggleAt < DOUBLE_CLICK_MS) return;
        pendingToggleAt = 0;
        module.toggle();
        GuiPrefs.touch(module);
    }

    void clickHeader() {
        if (script != null) {
            long now = System.currentTimeMillis();
            if (pendingToggleAt != 0 && now - pendingToggleAt < DOUBLE_CLICK_MS) {
                pendingToggleAt = 0;
                editScript.accept(script);
            } else {
                pendingToggleAt = now;
            }
            press.kick(5);
            return;
        }
        module.toggle();
        GuiPrefs.touch(module);
        press.kick(5);
    }

    static final String SCRIPT_PREFIX = "ruhtles-script:";

    /** Reads a script share code from the clipboard and saves it under a free name. */
    static void importScript(Notifier notifier) {
        String clip = net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard().strip();
        if (!clip.startsWith(SCRIPT_PREFIX)) {
            notifier.notify(Lang.tr("The clipboard has no script"), true);
            return;
        }
        try {
            String body = clip.substring(SCRIPT_PREFIX.length()).replaceAll("\\s", "");
            com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(new String(java.util.Base64.getUrlDecoder().decode(body),
                java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            String base = json.get("name").getAsString().replaceAll("[^\\p{L}\\p{N}_\\- ]", "").strip();
            if (base.isEmpty()) base = "Imported";
            dev.scripting.ScriptManager scripts = dev.scripting.ScriptManager.get();
            String name = base;
            for (int i = 2; scripts.names().contains(name); i++) name = base + " " + i;
            scripts.save(name, json.get("code").getAsString());
            notifier.notify(Lang.format("Imported %s", name), false);
        } catch (Exception e) {
            notifier.notify(Lang.tr("The clipboard has no script"), true);
        }
    }

    private void openMenu(float mouseX, float mouseY) {
        if (popovers == null) return;
        List<MenuPopover.Item> items = new ArrayList<>();
        if (script != null) {
            String name = script;
            items.add(MenuPopover.Item.of(Lang.tr("Edit script"), () -> editScript.accept(name)).detail(name));
            dev.scripting.ScriptManager scripts = dev.scripting.ScriptManager.get();
            items.add(MenuPopover.Item.of(Lang.tr("Rename"), () -> {
                if (popovers != null) popovers.toggle(new TextPromptPopover(name, Lang.format("Rename %s", name), name, mouseX, mouseY, to -> {
                    if (to.equals(name)) return true;
                    if (!scripts.rename(name, to)) {
                        notifier.notify(Lang.tr("That name is taken or not allowed"), true);
                        return false;
                    }
                    notifier.notify(Lang.format("Renamed to %s", to), false);
                    return true;
                }));
            }));
            items.add(MenuPopover.Item.of(Lang.tr("Duplicate"), () -> {
                String copy = name + " copy";
                for (int i = 2; scripts.names().contains(copy); i++) copy = name + " copy " + i;
                scripts.save(copy, scripts.read(name));
                notifier.notify(Lang.format("Duplicated as %s", copy), false);
            }));
            items.add(MenuPopover.Item.of(Lang.tr("Reload"), () -> scripts.reload(name)));
            items.add(MenuPopover.Item.of(Lang.tr("Open in folder"), () -> {
                try {
                    com.mojang.blaze3d.Blaze3D.openPath(scripts.dir());
                } catch (Throwable e) {
                    notifier.notify(Lang.tr("Could not open the folder"), true);
                }
            }));
            items.add(MenuPopover.Item.of(Lang.tr("Copy code"), () -> {
                net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(scripts.read(name));
                notifier.notify(Lang.format("Copied the code of %s", name), false);
            }));
            items.add(MenuPopover.Item.of(Lang.tr("Copy share code"), () -> {
                com.google.gson.JsonObject json = new com.google.gson.JsonObject();
                json.addProperty("name", name);
                json.addProperty("code", scripts.read(name));
                String code = SCRIPT_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(code);
                notifier.notify(Lang.format("Copied a share code of %s", name), false);
            }));
            items.add(MenuPopover.Item.of(Lang.tr("Import from clipboard"), () -> importScript(notifier)));
            items.add(MenuPopover.Item.of(Lang.tr("Delete script"), () -> {
                if (scripts.delete(name)) notifier.notify(Lang.format("Deleted %s", name), false);
            }).confirm(Lang.tr("Click again to delete")));
            items.add(MenuPopover.Item.separator());
        }
        items.add(MenuPopover.Item.of(Lang.tr(expanded ? "Hide settings" : "Show settings"), () -> setExpanded(!expanded)).enabled(expandable()));
        boolean favorite = GuiPrefs.isFavorite(module);
        items.add(MenuPopover.Item.of(Lang.tr(favorite ? "Remove from favorites" : "Add to favorites"), () -> {
            if (GuiPrefs.toggleFavorite(module)) starBurst = true;
            starPop.kick(10);
        }));
        items.add(MenuPopover.Item.separator());
        items.add(MenuPopover.Item.of(Lang.tr("Copy settings"), () -> {
            com.google.gson.JsonObject json = new com.google.gson.JsonObject();
            for (Setting<?> setting : module.getSettings()) json.add(setting.name, setting.save());
            copied = json;
            copiedFrom = module;
            notifier.notify(Lang.format("Copied the settings of %s", module.name), false);
        }).enabled(!components.isEmpty()));
        boolean canPaste = copied != null && copiedFrom != null && copiedFrom.getClass() == module.getClass();
        items.add(MenuPopover.Item.of(Lang.tr("Paste settings"), () -> {
            com.google.gson.JsonObject json = copied;
            if (json == null) return;
            for (Setting<?> setting : module.getSettings()) {
                com.google.gson.JsonElement value = json.get(setting.name);
                if (value != null) setting.load(value);
            }
            GuiPrefs.touch(module);
            notifier.notify(Lang.format("Pasted the settings into %s", module.name), false);
        }).enabled(canPaste));
        int presetCount = dev.core.module.presets.ModulePresets.list(module).size();
        items.add(MenuPopover.Item.of(Lang.tr("Presets"), () -> {
            if (popovers != null) popovers.toggle(new PresetsPopover(module, module, notifier, mouseX, mouseY));
        }).enabled(!components.isEmpty()).detail(presetCount > 0 ? String.valueOf(presetCount) : null));
        items.add(MenuPopover.Item.of(Lang.tr("Reset settings"), () -> {
            for (Setting<?> setting : module.getSettings()) setting.reset();
            GuiPrefs.touch(module);
            notifier.notify(Lang.format("Reset %s", module.name), false);
        }).enabled(!components.isEmpty()).confirm(Lang.tr("Click again to reset")));
        items.add(MenuPopover.Item.separator());
        items.add(MenuPopover.Item.of(Lang.tr("Set bind"), () -> {
            bindListening = true;
            press.kick(3);
        }).detail(module.bind.isBound() ? module.bind.keyName() : Lang.tr("None")));
        popovers.toggle(new MenuPopover(this, module.name, items, mouseX, mouseY, null));
    }

    private boolean overStar(float mouseX, float mouseY) {
        return starX > 0 && Math.abs(mouseX - starX) <= 7 && Math.abs(mouseY - starY) <= 7;
    }

    float[] chipBounds() {
        return new float[] { chipX, chipY, chipWidth, CHIP_HEIGHT };
    }

    private static final float CHIP_HEIGHT = 18;
    private final Animation chipHover = new Animation(0);
    private float chipX;
    private float chipY;
    private float chipWidth;
    private PopoverHost popovers;
    private boolean bindListening;
    private final Animation chipListen = new Animation(0);
    private final Animation chipGrow = new Animation(0);
    private final Animation chipBound = new Animation(-1);
    private final Animation holdDot = new Animation(-1);
    private final Animation switchHover = new Animation(0);
    private final TextSwap chipText = new TextSwap();

    private void drawBindChip(GuiContext context, Renderer2D r, float switchX) {
        popovers = context.popovers;
        boolean bound = module.bind.isBound();
        String text = bound ? module.bind.keyName() : Lang.tr("None");
        float size = Theme.LABEL_SIZE - 1;
        float textWidth = Theme.MEDIUM.width(text, size) + 14;
        if (chipGrow.get() <= 0) chipGrow.set(textWidth);
        chipWidth = context.animate(chipGrow, bindListening ? Math.max(textWidth, 34) : textWidth, 1.3f);
        chipX = switchX - 8 - chipWidth;
        chipY = y + SWITCH_Y + SWITCH_HEIGHT / 2 - CHIP_HEIGHT / 2;
        boolean hovered = context.isHovered(chipX, chipY, chipWidth, CHIP_HEIGHT);
        if (hovered) context.tooltip(Lang.format("%s bind", module.name), Lang.tr("Click to set the key and how it works"));
        float hover = context.animate(chipHover, hovered || popovers.isOpen(this) ? 1 : 0, 1.4f);
        r.pushAlpha(1);
        float waiting = context.animate(chipListen, bindListening ? 1 : 0, 1.3f);
        r.rect(chipX, chipY, chipWidth, CHIP_HEIGHT, 5, Color.lerp(Theme.KEY, 0x26FFFFFF, Math.max(hover, waiting)));
        if (waiting > 0.01f) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(context.time * 6);
            r.outline(chipX, chipY, chipWidth, CHIP_HEIGHT, 5, 1, Color.multiplyAlpha(context.theme.accent, waiting * pulse));
            float dotsY = chipY + CHIP_HEIGHT / 2;
            for (int i = 0; i < 3; i++) {
                float hop = (float) Math.max(0, Math.sin(context.time * 7 - i * 0.7)) * 2f;
                r.circle(chipX + chipWidth / 2 + (i - 1) * 5, dotsY - hop, 1.2f, Color.multiplyAlpha(Theme.TEXT, waiting));
            }
        }
        r.pushAlpha(1 - waiting);
        if (chipBound.get() < 0) chipBound.set(bound ? 1 : 0);
        float boundShown = context.animate(chipBound, bound ? 1 : 0, 1.3f);
        if (!bindListening) chipText.update(text, context.delta);
        boolean rolling = chipText.progress() < 1;
        if (rolling) r.pushClip(chipX, chipY, chipWidth, CHIP_HEIGHT);
        chipText.draw(r, Theme.MEDIUM, chipX + 7, Theme.textY(Theme.MEDIUM, size, chipY + CHIP_HEIGHT / 2), size, Color.lerp(Theme.MUTED, Theme.TEXT, boundShown), 0);
        if (rolling) r.popClip();
        boolean hold = bound && module.bindMode.is("Hold");
        if (holdDot.get() < 0) holdDot.set(hold ? 1 : 0);
        float dot = context.animate(holdDot, hold ? 1 : 0, 1.4f);
        if (dot > 0.01f) r.circle(chipX + chipWidth - 3.5f, chipY + 3.5f, 1.6f * Animation.easeOutBack(dot), Color.multiplyAlpha(context.theme.accent, Animation.clamp01(dot * 1.5f)));
        r.popAlpha();
        r.popAlpha();
    }

    private boolean overChip(float mouseX, float mouseY) {
        return mouseX >= chipX && mouseX < chipX + chipWidth && mouseY >= chipY && mouseY < chipY + CHIP_HEIGHT;
    }

    private void drawSwitch(GuiContext context, Renderer2D r, Theme theme, float switchX, float switchY, float on, boolean hovered) {
        float centerY = switchY + SWITCH_HEIGHT / 2;

        float rippled = context.animate(ripple, 1, 0.45f);
        if (rippled < 0.999f) {
            float grow = Animation.easeOutCubic(rippled) * 7;
            r.outline(switchX - grow, switchY - grow, SWITCH_WIDTH + grow * 2, SWITCH_HEIGHT + grow * 2, SWITCH_HEIGHT / 2 + grow, 1.2f,
                Color.multiplyAlpha(theme.accent, (1 - rippled) * 0.5f));
        }

        r.rect(switchX, switchY, SWITCH_WIDTH, SWITCH_HEIGHT, SWITCH_HEIGHT / 2, Color.lerp(Theme.SWITCH_OFF, theme.accent, on));

        float stretch = context.spring(knobStretch, 0, 260, 13);
        float travel = SWITCH_WIDTH - KNOB_RADIUS * 2 - 4;
        float knobCenter = switchX + 2 + KNOB_RADIUS + travel * Animation.easeInOutCubic(on);
        float knobWidth = KNOB_RADIUS * 2 + Math.min(Math.abs(stretch) * 0.9f, 7) + 0.6f * context.animate(switchHover, hovered ? 1 : 0, 1.4f);
        float knobHeight = KNOB_RADIUS * 2 - Math.min(Math.abs(stretch) * 0.15f, 1.5f);
        float shift = Math.clamp(-stretch * 0.35f, -3, 3);
        knobCenter = Math.clamp(knobCenter + shift, switchX + 2 + knobWidth / 2, switchX + SWITCH_WIDTH - 2 - knobWidth / 2);
        int knobColor = Color.lerp(Theme.KNOB_OFF, theme.onAccent(), on);
        r.rect(knobCenter - knobWidth / 2, centerY - knobHeight / 2, knobWidth, knobHeight, knobHeight / 2, knobColor);

        if (burst) {
            burst = false;
            float px = switchX + SWITCH_WIDTH - 2 - KNOB_RADIUS;
            context.particles.burst(px, centerY, 7, Particles.Kind.SPARKLE, theme.accent, 46);
            context.particles.burst(px, centerY, 3, Particles.Kind.HEART, theme.accent, 34);
        }
    }

    private void renderSettings(GuiContext context, Renderer2D r, float open) {
        float extra = descriptionExtra();
        float top = y + HEADER_HEIGHT + extra;
        float visibleHeight = Math.max(0, settingsHeight() * open - extra * (1 - open));
        boolean hoverAllowed = context.hoverAllowed;
        float innerX = x + PADDING;
        float innerWidth = width - PADDING * 2;

        r.pushClip(x, top - 2, width, visibleHeight + 4);
        r.pushAlpha(open);

        float componentY = top;
        Component.Kind previous = null;
        int index = 0;
        for (int i = 0; i < components.size(); i++) {
            float shown = Animation.easeInOutCubic(visibility.get(i).get());
            if (shown <= 0.001f) continue;

            Component<?> component = components.get(i);
            float spacing = spacing(previous, component.kind()) * shown;
            componentY += spacing;
            float height = component.height() * shown;
            context.hoverAllowed = hoverAllowed && shown > 0.99f && open > 0.99f && context.mouseY < top + visibleHeight;

            float row = Animation.clamp01(open * 1.4f - index * 0.04f);
            r.push();
            r.translate((1 - Animation.easeOutCubic(row)) * 8, 0);
            r.pushAlpha(shown * row);
            if (shown < 0.999f) r.pushClip(x, componentY - 2, width, height + 4);
            component.render(context, innerX, componentY, innerWidth);
            if (shown < 0.999f) r.popClip();
            r.popAlpha();
            r.pop();

            componentY += height;
            previous = component.kind();
            index++;
        }

        context.hoverAllowed = hoverAllowed && open > 0.99f && context.mouseY < top + visibleHeight;
        renderRelated(context, r, innerX, componentY, Animation.clamp01(open * 1.4f - index * 0.04f));
        context.hoverAllowed = hoverAllowed;
        r.popAlpha();
        r.popClip();
    }

    private void renderRelated(GuiContext context, Renderer2D r, float x, float top, float row) {
        List<Module> list = shownRelated();
        java.util.Arrays.fill(relatedBounds, 0);
        if (list.isEmpty()) return;
        float size = Theme.DESCRIPTION_SIZE;
        float centerY = top + RELATED_HEIGHT / 2 + 3;
        float textY = Theme.textY(Theme.REGULAR, size, centerY);
        r.push();
        r.translate((1 - Animation.easeOutCubic(row)) * 8, 0);
        r.pushAlpha(row);
        String lead = Lang.tr("Works well with:") + " ";
        r.text(Theme.REGULAR, lead, x, textY, size, Theme.MUTED);
        float textX = x + Theme.REGULAR.width(lead, size);
        for (int i = 0; i < list.size(); i++) {
            Module other = list.get(i);
            int index = related.indexOf(other);
            float nameWidth = Theme.REGULAR.width(other.name, size);
            boolean over = context.isHovered(textX - 2, centerY - 8, nameWidth + 4, 16);
            if (over) context.tooltip(other.name, Lang.tr("Opens its card"));
            float hover = context.animate(relatedHovers.get(index), over ? 1 : 0, 1.4f);
            r.text(Theme.REGULAR, other.name, textX, textY, size, Color.lerp(Theme.LABEL, Theme.TEXT, hover));
            relatedBounds[index * 4] = textX - 2;
            relatedBounds[index * 4 + 1] = centerY - 8;
            relatedBounds[index * 4 + 2] = nameWidth + 4;
            relatedBounds[index * 4 + 3] = 16;
            textX += nameWidth;
            if (i < list.size() - 1) {
                r.text(Theme.REGULAR, ", ", textX, textY, size, Theme.MUTED);
                textX += Theme.REGULAR.width(", ", size);
            }
        }
        r.popAlpha();
        r.pop();
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;

        if (mouseY < y + HEADER_HEIGHT) {
            if (overStar(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_LEFT) {
                if (GuiPrefs.toggleFavorite(module)) starBurst = true;
                starPop.kick(10);
                return true;
            }
            if (overChip(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_LEFT) {
                bindListening = !bindListening;
                press.kick(3);
                return true;
            }
            if (overEdit(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_LEFT) {
                if (script != null) editScript.accept(script);
                return true;
            }
            if (overChevron(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_LEFT) {
                setExpanded(!expanded);
                return true;
            }
            if (popovers != null && overChip(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_RIGHT) {
                bindListening = false;
                popovers.toggle(new SettingsPopover(this, "", java.util.List.of(
                    new SettingsPopover.Entry(module.bind, () -> true),
                    new SettingsPopover.Entry(module.bindMode, () -> true, true)), mouseX, mouseY));
                return true;
            }
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                module.toggle();
                GuiPrefs.touch(module);
                press.kick(5);
                return true;
            }

            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                press.kick(3);
                openMenu(mouseX, mouseY);
                return true;
            }

            return false;
        }

        if (expand.get() < 0.9f) return false;

        for (int i = 0; i < related.size(); i++) {
            float[] b = relatedBounds;
            if (b[i * 4 + 2] > 0 && mouseX >= b[i * 4] && mouseX < b[i * 4] + b[i * 4 + 2] && mouseY >= b[i * 4 + 1] && mouseY < b[i * 4 + 1] + b[i * 4 + 3]) {
                if (button == InputConstants.MOUSE_BUTTON_LEFT) openModule.accept(related.get(i));
                return true;
            }
        }

        boolean used = false;
        for (int i = 0; i < components.size(); i++) {
            if (visibility.get(i).get() < 0.99f) continue;
            used |= components.get(i).mouseClicked(mouseX, mouseY, button);
        }

        if (used) GuiPrefs.touch(module);
        return used;
    }

    void mouseReleased(float mouseX, float mouseY, int button) {
        for (Component<?> component : components) component.mouseReleased(mouseX, mouseY, button);
    }

    boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (expand.get() < 0.9f || !isOver(mouseX, mouseY)) return false;
        for (int i = 0; i < components.size(); i++) {
            if (visibility.get(i).get() >= 0.99f && components.get(i).mouseScrolled(mouseX, mouseY, amount)) {
                GuiPrefs.touch(module);
                return true;
            }
        }
        return false;
    }

    boolean keyPressed(int key) {
        if (bindListening) {
            bindListening = false;
            if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) module.bind.set(dev.core.module.setting.KeybindSetting.NONE);
            else if (key != InputConstants.KEY_ESCAPE) module.bind.set(key);
            if (key != InputConstants.KEY_ESCAPE) GuiPrefs.touch(module);
            press.kick(4);
            return true;
        }
        for (Component<?> component : components) {
            if (component.isCapturingKeys()) return component.keyPressed(key);
        }

        return false;
    }

    boolean charTyped(int codepoint) {
        for (Component<?> component : components) {
            if (component.isCapturingKeys()) return component.charTyped(codepoint);
        }
        return false;
    }

    void clickedAnywhere(float mouseX, float mouseY) {
        if (bindListening && !overChip(mouseX, mouseY)) bindListening = false;
        for (Component<?> component : components) {
            if (component.isCapturingKeys() && !component.contains(mouseX, mouseY)) component.cancelInput();
        }
    }

    void cancelInput() {
        for (Component<?> component : components) component.cancelInput();
    }

    boolean isCapturingKeys() {
        if (bindListening) return true;
        for (Component<?> component : components) {
            if (component.isCapturingKeys()) return true;
        }

        return false;
    }
}
