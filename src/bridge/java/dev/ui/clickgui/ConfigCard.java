package dev.ui.clickgui;

import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.TextSwap;
import dev.ui.kit.Theme;
import dev.ui.kit.Animation;
import dev.ui.kit.Notifier;
import dev.ui.kit.Spring;
import dev.ui.kit.TextField;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import dev.core.config.ConfigManager;
import dev.ui.kit.component.Component;
import dev.ui.kit.component.Components;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ConfigCard {
    static final float ROW_HEIGHT = 24;
    private static final float FIELD_HEIGHT = 26;
    private static final float HEADER = 34;
    private static final float FOOTER = 30;
    private static final float RADIUS = 10;
    private static final long REFRESH_MS = 1000;
    private static final long DELETE_CONFIRM_MS = 3000;

    private final ConfigManager configs;
    private final Notifier notifier;
    private final PopoverHost popovers;
    private final TextField nameField = new TextField("New config name", 32, codepoint ->
        Character.isLetterOrDigit(codepoint) || codepoint == ' ' || codepoint == '-' || codepoint == '_');
    private final Component<?> autosave;
    private final Map<String, Animation> hovers = new HashMap<>();
    private final Map<String, Animation> appear = new HashMap<>();
    private final Map<String, Float> rowPositions = new HashMap<>();
    private final Map<String, Animation> boundShown = new HashMap<>();
    private final Map<String, Spring> boundPops = new HashMap<>();
    private final Animation plusHover = new Animation(0);
    private final Animation folderHover = new Animation(0);
    private final Animation activeY = new Animation(Float.NaN);
    private final Animation autosaveOn = new Animation(1);
    private final Animation autosaveHover = new Animation(0);
    private final Spring plusSpin = new Spring(0);
    private final Map<String, Animation> glide = new HashMap<>();
    private final Map<String, Animation> activeShown = new HashMap<>();
    private final Map<String, Animation> deleteShown = new HashMap<>();
    private final Animation rowsShown = new Animation(Float.NaN);
    private final Animation dirtyShown = new Animation(0);
    private final TextSwap countText = new TextSwap();
    private final Map<String, Leaving> leaving = new java.util.LinkedHashMap<>();

    private static final class Leaving {
        final float top;
        final Animation fade = new Animation(1);

        Leaving(float top) {
            this.top = top;
        }
    }

    private List<String> names = List.of();
    private long listedAt;
    private @Nullable String pendingDelete;
    private long pendingDeleteAt;
    private float x;
    private float y;
    private float width;
    private float buttonTop;

    ConfigCard(ConfigManager configs, Notifier notifier, PopoverHost popovers) {
        this.configs = configs;
        this.notifier = notifier;
        this.popovers = popovers;
        this.autosave = Components.create(configs.autosave);
    }

    float height() {
        long now = System.currentTimeMillis();
        if (now - listedAt > REFRESH_MS) refresh();
        if (Float.isNaN(rowsShown.get())) rowsShown.set(names.size());
        return HEADER + FIELD_HEIGHT + 6 + rowsShown.get() * ROW_HEIGHT + FOOTER + 6;
    }

    int count() {
        return names.size();
    }

    void render(GuiContext context, float x, float y, float width, float appearProgress) {
        this.x = x;
        this.y = y;
        this.width = width;
        Renderer2D r = context.renderer;
        Theme theme = context.theme;
        if (pendingDelete != null && System.currentTimeMillis() - pendingDeleteAt > DELETE_CONFIRM_MS) pendingDelete = null;
        height();
        context.animate(rowsShown, names.size(), 0.9f);
        float height = height();

        float eased = Animation.easeOutBack(appearProgress);
        r.push();
        r.translate(0, (1 - eased) * 18);
        r.pushAlpha(Animation.clamp01(appearProgress * 1.6f));

        r.rect(x, y, width, height, RADIUS, Theme.CARD);

        float textX = x + ModuleCard.PADDING;
        float inner = width - ModuleCard.PADDING * 2;
        float headerCenter = y + HEADER / 2 + 1;
        r.text(Theme.MEDIUM, Lang.tr("Configs"), textX, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, headerCenter), Theme.NAME_SIZE, Theme.TEXT);
        String count = Integer.toString(names.size());
        countText.draw(r, Theme.MEDIUM, count, x + width - ModuleCard.PADDING, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, headerCenter), Theme.DESCRIPTION_SIZE, Theme.MUTED, 1, context.delta);

        float rowY = y + HEADER;
        renderField(context, r, theme, textX, rowY, inner);
        rowY += FIELD_HEIGHT + 6;

        String current = configs.current();
        rowPositions.clear();
        Float activeTop = null;
        for (String name : names) {
            rowPositions.put(name, rowY);
            if (name.equals(current)) activeTop = rowY;
            rowY += ROW_HEIGHT;
        }

        if (activeTop != null) {
            if (Float.isNaN(activeY.get())) activeY.set(activeTop);
            float highlight = context.animate(activeY, activeTop, 0.9f);
            r.rect(x + 6, highlight + 1, width - 12, ROW_HEIGHT - 2, 7, 0x0AFFFFFF);
        }

        for (java.util.Iterator<Map.Entry<String, Leaving>> iterator = leaving.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<String, Leaving> entry = iterator.next();
            Leaving gone = entry.getValue();
            float fade = context.animate(gone.fade, 0, 1.1f);
            if (fade <= 0.01f) {
                iterator.remove();
                continue;
            }
            float centerY = gone.top + ROW_HEIGHT / 2;
            String shown = Theme.MEDIUM.trim(entry.getKey(), Theme.LABEL_SIZE, width - 140);
            r.text(Theme.MEDIUM, shown, x + 24 + (1 - fade) * 16, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE,
                Color.multiplyAlpha(Theme.ERROR, fade * fade));
        }

        for (String name : names) {
            float entered = context.animate(appear.computeIfAbsent(name, n -> new Animation(0)), 1, 0.7f);
            float target = rowPositions.get(name);
            Animation slot = glide.computeIfAbsent(name, n -> new Animation(target));
            float top = context.animate(slot, target, 1.1f);
            r.pushAlpha(entered);
            r.push();
            r.translate((1 - Animation.easeOutCubic(entered)) * 12, 0);
            renderConfig(context, r, theme, name, top, name.equals(current));
            r.pop();
            r.popAlpha();
        }

        renderFooter(context, r, theme, textX, y + HEADER + FIELD_HEIGHT + 6 + rowsShown.get() * ROW_HEIGHT + 6, inner);
        r.popAlpha();
        r.pop();
    }

    private void renderFooter(GuiContext context, Renderer2D r, Theme theme, float textX, float top, float inner) {
        r.rect(textX, top - 3, inner, 1, Theme.CARD_BORDER);
        buttonTop = top;
        float centerY = top + FOOTER / 2 - 2;

        boolean overSwitch = context.isHovered(textX - 2, top, inner / 2, FOOTER - 4);
        float hover = context.animate(autosaveHover, overSwitch ? 1 : 0, 1.3f);
        float on = context.animate(autosaveOn, configs.autosave.isEnabled() ? 1 : 0, 1.2f);
        float switchWidth = 22;
        float switchHeight = 12;
        r.rect(textX, centerY - switchHeight / 2, switchWidth, switchHeight, switchHeight / 2, Color.lerp(Theme.SWITCH_OFF, theme.accent, on));
        float knob = textX + switchHeight / 2 + (switchWidth - switchHeight) * Animation.easeInOutCubic(on);
        r.circle(knob, centerY, switchHeight / 2 - 2, Color.lerp(Theme.KNOB_OFF, theme.onAccent(), on));
        r.text(Theme.REGULAR, Lang.tr("Autosave"), textX + switchWidth + 8, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE + 0.5f, centerY), Theme.DESCRIPTION_SIZE + 0.5f, Color.lerp(Theme.LABEL, Theme.TEXT, hover * 0.6f));

        String label = Lang.tr("Open folder");
        float labelSize = Theme.DESCRIPTION_SIZE + 0.5f;
        float labelWidth = Theme.REGULAR.width(label, labelSize);
        float right = textX + inner;
        boolean overFolder = context.isHovered(right - labelWidth - 18, top, labelWidth + 18, FOOTER - 4);
        float hovered = context.animate(folderHover, overFolder ? 1 : 0, 1.3f);
        int color = Color.lerp(Theme.MUTED, Theme.TEXT, hovered);
        Icons.folder(r, right - labelWidth - 9, centerY - hovered * 0.6f, 9, color);
        r.text(Theme.REGULAR, label, right - labelWidth, Theme.textY(Theme.REGULAR, labelSize, centerY), labelSize, color);
    }

    private void renderField(GuiContext context, Renderer2D r, Theme theme, float fieldX, float fieldY, float inner) {
        nameField.render(context, r, fieldX, fieldY, inner, FIELD_HEIGHT);

        float plusCenterX = fieldX + inner - FIELD_HEIGHT / 2;
        float plusCenterY = fieldY + FIELD_HEIGHT / 2;
        boolean overPlus = context.isHovered(fieldX + inner - FIELD_HEIGHT, fieldY, FIELD_HEIGHT, FIELD_HEIGHT);
        if (overPlus) context.tooltip(Lang.tr("Save as new"), Lang.tr("Saves the current modules under the typed name"));
        float hovered = context.animate(plusHover, overPlus || !nameField.text.isEmpty() ? 1 : 0, 1.2f);
        float spin = context.spring(plusSpin, 0, 200, 12);
        float size = FIELD_HEIGHT - 8;
        if (hovered > 0.01f) r.rect(plusCenterX - size / 2, plusCenterY - size / 2, size, size, 6, Color.multiplyAlpha(theme.accent, hovered));
        r.push();
        r.rotate(spin * 90, plusCenterX, plusCenterY);
        Icons.plus(r, plusCenterX, plusCenterY, 8, Color.lerp(Theme.MUTED, theme.onAccent(), hovered));
        r.pop();
    }

    private void renderConfig(GuiContext context, Renderer2D r, Theme theme, String name, float rowY, boolean active) {
        boolean hovered = context.isHovered(x + 6, rowY, width - 12, ROW_HEIGHT);
        float hover = context.animate(hovers.computeIfAbsent(name, n -> new Animation(0)), hovered ? 1 : 0, 1.3f);
        boolean deleting = name.equals(pendingDelete);

        if (hover > 0.01f && !active) r.rect(x + 6, rowY + 1, width - 12, ROW_HEIGHT - 2, 7, Color.multiplyAlpha(0x08FFFFFF, hover));

        float centerY = rowY + ROW_HEIGHT / 2;
        float on = context.animate(activeShown.computeIfAbsent(name, n -> new Animation(active ? 1 : 0)), active ? 1 : 0, 1.2f);
        int textColor = Color.lerp(Color.lerp(Theme.LABEL, Theme.TEXT, hover), Theme.TEXT, on);
        String shown = Theme.MEDIUM.trim(name, Theme.LABEL_SIZE, width - 140);
        if (shown.length() < name.length()) shown += "…";
        if (on > 0.01f) r.circle(x + 16, centerY, 2 * Animation.easeOutBack(on), Color.multiplyAlpha(theme.accent, Animation.clamp01(on * 1.5f)));
        float nameX = x + 24 + hover * 2;
        r.text(Theme.MEDIUM, shown, nameX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, centerY), Theme.LABEL_SIZE, textColor);

        String server = ConfigManager.currentServer();
        boolean bound = server != null && name.equals(configs.boundConfig(server));
        float boundIn = context.animate(boundShown.computeIfAbsent(name, n -> new Animation(bound ? 1 : 0)), bound ? 1 : 0, 1.1f);
        float pop = context.spring(boundPops.computeIfAbsent(name, n -> new Spring(0)), 0, 380, 12);
        if (boundIn > 0.01f) {
            float globeX = nameX + Theme.MEDIUM.width(shown, Theme.LABEL_SIZE) + 9;
            float globeSize = 10 * Animation.easeOutBack(boundIn) * (1 + pop * 0.08f);
            r.push();
            r.rotate(pop * 12, globeX, centerY);
            r.icon(dev.gfx.canvas.font.IconFont.GLOBE, globeX, centerY, globeSize, Color.multiplyAlpha(theme.accent, Animation.clamp01(boundIn)));
            r.pop();
            if (context.isHovered(globeX - 6, rowY, 12, ROW_HEIGHT) && hover > 0.5f && !context.isHovered(x + width - 90, rowY, 90, ROW_HEIGHT)) {
                context.tooltip(Lang.format("Bound to %s", server), Lang.format("%s loads when you join %s", name, server));
            }
        }

        if (active) {
            float dirty = context.animate(dirtyShown, configs.isDirty() && hover < 0.5f ? 1 : 0, 1.3f);
            if (dirty > 0.01f) {
                float pulse = 0.6f + 0.4f * (float) Math.sin(context.time * 4);
                r.circle(x + width - 20, centerY, 2.2f * Animation.easeOutBack(dirty), Color.multiplyAlpha(theme.accent, pulse * dirty));
            }
        }

        float iconAlpha = Math.max(hover, deleting || popovers.isOpen(historyOwner(name)) ? 1 : 0);
        if (iconAlpha > 0.01f) {
            r.pushAlpha(iconAlpha);
            float bindX = x + width - 80;
            float historyX = x + width - 60;
            float saveX = x + width - 40;
            float deleteX = x + width - 20;
            boolean overBind = context.isHovered(bindX - 8, rowY, 16, ROW_HEIGHT);
            boolean overHistory = context.isHovered(historyX - 8, rowY, 16, ROW_HEIGHT);
            boolean overSave = context.isHovered(saveX - 8, rowY, 16, ROW_HEIGHT);
            boolean overDelete = context.isHovered(deleteX - 8, rowY, 16, ROW_HEIGHT);
            int bindColor = server == null ? Theme.MUTED : bound ? theme.accent : overBind ? Theme.TEXT : Theme.LABEL;
            r.icon(dev.gfx.canvas.font.IconFont.GLOBE, bindX + (1 - iconAlpha) * 6, centerY, 10, bindColor);
            r.icon(dev.gfx.canvas.font.IconFont.CLOCK, historyX + (1 - iconAlpha) * 6, centerY, 10, overHistory || popovers.isOpen(historyOwner(name)) ? Theme.TEXT : Theme.LABEL);
            Icons.disk(r, saveX + (1 - iconAlpha) * 6, centerY, 9, overSave ? Theme.TEXT : Theme.LABEL);

            float armed = context.animate(deleteShown.computeIfAbsent(name, n -> new Animation(0)), deleting ? 1 : 0, 1.5f);
            float shake = (float) Math.sin(context.time * 40) * 0.8f * armed;
            int deleteColor = Color.lerp(overDelete ? Color.lerp(Theme.TEXT, Theme.ERROR, 0.6f) : Theme.LABEL, Theme.ERROR, armed);
            Icons.cross(r, deleteX + (1 - iconAlpha) * 6 + shake, centerY, 7, deleteColor);
            r.popAlpha();

            if (overBind) {
                if (server == null) context.tooltip(Lang.tr("Bind to server"), Lang.format("Join a server to bind %s to it", name));
                else if (bound) context.tooltip(Lang.format("Unbind from %s", server), Lang.format("%s stops loading %s", server, name));
                else context.tooltip(Lang.format("Bind to %s", server), Lang.format("%s will load every time you join %s", name, server));
            } else if (overHistory) context.tooltip(Lang.tr("History"), Lang.format("The last %d saves of %s, click one to go back", ConfigManager.HISTORY_SIZE, name));
            else if (overSave) context.tooltip(Lang.tr("Save"), Lang.format("Overwrites %s with the current modules", name));
            else if (overDelete) context.tooltip(Lang.tr("Delete"), deleting ? Lang.format("Click again to delete %s", name) : Lang.format("Deletes %s", name));
            else if (hovered) context.tooltip(name, Lang.tr(active ? "The active config, changes are saved into it" : "Click to load"));
        }
    }

    boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height();
    }

    boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;

        float[] field = nameField.bounds();
        if (mouseX >= field[0] + field[2] - FIELD_HEIGHT && mouseX < field[0] + field[2] && mouseY >= field[1] && mouseY < field[1] + field[3]) {
            plusSpin.kick(8);
            create();
            return true;
        }

        if (nameField.isOver(mouseX, mouseY)) {
            nameField.focused = true;
            return true;
        }

        for (Map.Entry<String, Float> row : rowPositions.entrySet()) {
            float rowY = row.getValue();
            if (mouseY < rowY || mouseY >= rowY + ROW_HEIGHT || mouseX < x + 6 || mouseX >= x + width - 6) continue;
            clickConfig(row.getKey(), mouseX, mouseY, button);
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_LEFT && mouseY >= buttonTop && mouseY < buttonTop + FOOTER - 4) {
            if (mouseX < x + width / 2) configs.autosave.toggle();
            else openFolder();
        }
        return true;
    }

    private void clickConfig(String name, float mouseX, float mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;

        if (mouseX >= x + width - 88 && mouseX < x + width - 68) {
            pendingDelete = null;
            toggleBinding(name);
            return;
        }

        if (mouseX >= x + width - 68 && mouseX < x + width - 48) {
            pendingDelete = null;
            openHistory(name, mouseX, mouseY);
            return;
        }

        if (mouseX >= x + width - 28) {
            if (!name.equals(pendingDelete)) {
                pendingDelete = name;
                pendingDeleteAt = System.currentTimeMillis();
                return;
            }

            pendingDelete = null;
            if (configs.delete(name)) notifier.notify(Lang.format("Deleted %s", name), false);
            else notifier.notify(Lang.format("Could not delete %s", name), true);
            refresh();
            return;
        }

        pendingDelete = null;
        if (mouseX >= x + width - 48) {
            if (configs.save(name)) {
                dev.features.visuals.world.Sounds.alert(dev.game.ClientSounds.Sound.CONFIG_SAVE);
                notifier.notify(Lang.format("Saved %s", name), false);
            }
            else notifier.notify(Lang.format("Could not save %s", name), true);
        } else if (configs.load(name)) {
            dev.features.visuals.world.Sounds.alert(dev.game.ClientSounds.Sound.CONFIG_LOAD);
            notifier.notify(Lang.format("Loaded %s", name), false);
        } else {
            notifier.notify(Lang.format("Could not load %s, see the log", name), true);
        }

        refresh();
    }

    private void toggleBinding(String name) {
        String server = ConfigManager.currentServer();
        if (server == null) {
            notifier.notify(Lang.format("Join a server to bind %s to it", name), true);
            return;
        }

        boundPops.computeIfAbsent(name, n -> new Spring(0)).kick(8);
        if (name.equals(configs.boundConfig(server))) {
            configs.bindServer(server, null);
            notifier.notify(Lang.format("%s no longer loads %s", server, name), false);
        } else {
            configs.bindServer(server, name);
            notifier.notify(Lang.format("%s now loads on %s", name, server), false);
        }
    }

    private final Map<String, Object> historyOwners = new HashMap<>();

    private Object historyOwner(String name) {
        return historyOwners.computeIfAbsent(name, n -> new Object());
    }

    private void openHistory(String name, float anchorX, float anchorY) {
        List<ConfigManager.Snapshot> history = configs.history(name);
        List<MenuPopover.Item> items = new java.util.ArrayList<>();
        long now = System.currentTimeMillis();
        for (ConfigManager.Snapshot snapshot : history) {
            items.add(MenuPopover.Item.of(when(snapshot.time(), now), () -> {
                if (configs.restore(name, snapshot)) notifier.notify(Lang.format("Restored %s from %s", name, ago(snapshot.time(), System.currentTimeMillis())), false);
                else notifier.notify(Lang.format("Could not restore %s", name), true);
                refresh();
            }).detail(ago(snapshot.time(), now)).confirm(Lang.tr("Click again to restore")));
        }
        popovers.toggle(new MenuPopover(historyOwner(name), Lang.format("History of %s", name), items, anchorX, anchorY, Lang.tr("No saves yet, they show up here")));
    }

    private static String when(long time, long now) {
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDateTime at = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(time), zone);
        java.time.LocalDate today = java.time.LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), zone);
        String clock = at.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        if (at.toLocalDate().equals(today)) return Lang.format("Today %s", clock);
        if (at.toLocalDate().equals(today.minusDays(1))) return Lang.format("Yesterday %s", clock);
        java.util.Locale locale = Lang.russian() ? java.util.Locale.forLanguageTag("ru") : java.util.Locale.ENGLISH;
        return at.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", locale)) + " " + clock;
    }

    static String ago(long time, long now) {
        long seconds = Math.max(0, (now - time) / 1000);
        if (seconds < 60) return Lang.tr("just now");
        long minutes = seconds / 60;
        if (minutes < 60) return Lang.format("%d min ago", minutes);
        long hours = minutes / 60;
        if (hours < 24) return Lang.format("%d h ago", hours);
        long days = hours / 24;
        return days == 1 ? Lang.tr("1 day ago") : Lang.format("%d days ago", days);
    }

    private void create() {
        String name = ConfigManager.sanitize(nameField.text);
        if (name.isEmpty()) {
            nameField.focused = true;
            notifier.notify(Lang.tr("Type a name for the config first"), true);
            return;
        }

        boolean existed = configs.exists(name);
        if (configs.save(name)) {
            dev.features.visuals.world.Sounds.alert(dev.game.ClientSounds.Sound.CONFIG_SAVE);
            notifier.notify(Lang.format(existed ? "Overwrote %s" : "Created %s", name), false);
            nameField.text = "";
            nameField.focused = false;
        } else {
            notifier.notify(Lang.format("Could not save %s", name), true);
        }

        refresh();
    }

    private void openFolder() {
        try {
            Files.createDirectories(configs.directory());
            Blaze3D.openPath(configs.directory());
        } catch (IOException e) {
            notifier.notify(Lang.tr("Could not open the config folder"), true);
        }
    }

    private void refresh() {
        List<String> before = names;
        names = configs.list();
        listedAt = System.currentTimeMillis();
        for (String name : before) {
            if (names.contains(name)) continue;
            Animation slot = glide.remove(name);
            if (slot != null) leaving.put(name, new Leaving(slot.get()));
            appear.remove(name);
            activeShown.remove(name);
            deleteShown.remove(name);
        }
        for (String name : names) leaving.remove(name);
    }

    void mouseReleased(float mouseX, float mouseY, int button) {
    }

    void clickedAnywhere(float mouseX, float mouseY) {
        if (!nameField.isOver(mouseX, mouseY)) nameField.focused = false;
    }

    boolean keyPressed(int key, boolean control) {
        if (nameField.focused && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)) {
            create();
            return true;
        }

        return nameField.keyPressed(key, control);
    }

    boolean charTyped(int codepoint) {
        return nameField.charTyped(codepoint);
    }

    boolean isCapturingKeys() {
        return nameField.focused;
    }

    float[] fieldBounds() {
        return nameField.bounds();
    }

    float @Nullable [] rowBounds(String name) {
        Float top = rowPositions.get(name);
        return top == null ? null : new float[] { x + 6, top, width - 12, ROW_HEIGHT };
    }

    float deleteX() {
        return x + width - 20;
    }
}
