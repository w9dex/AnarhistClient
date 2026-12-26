package dev.ui.clickgui;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.core.module.Module;
import dev.core.module.presets.ModulePresets;
import dev.gfx.canvas.Renderer2D;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.GuiPrefs;
import dev.ui.kit.Lang;
import dev.ui.kit.Notifier;
import dev.ui.kit.Spring;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Saved presets of one module's settings: apply, save as, rename, delete, copy and paste as a share code. */
final class PresetsPopover implements Popover {
    private static final float WIDTH = 260;
    private static final float PADDING = 10;
    private static final float TITLE = 26;
    private static final float ROW = 24;
    private static final float FIELD = 26;
    private static final float RADIUS = 8;
    private static final int MAX_ROWS = 8;
    private static final long CONFIRM_MS = 3000;

    private final Object owner;
    private final Module module;
    private final Notifier notifier;
    private final float anchorX;
    private final float anchorY;
    private final Map<String, Animation> hovers = new HashMap<>();
    private final Map<String, Animation> buttonHovers = new HashMap<>();
    private final Animation fieldFocus = new Animation(0);
    private final Spring nudge = new Spring(0);
    private List<String> presets;
    private String field = "";
    private boolean focused;
    private @Nullable String renaming;
    private @Nullable String pendingDelete;
    private long pendingAt;
    private int scroll;
    private float x;
    private float y;
    private float height;
    private final List<float[]> hits = new ArrayList<>();
    private final List<Runnable> hitActions = new ArrayList<>();

    PresetsPopover(Object owner, Module module, Notifier notifier, float anchorX, float anchorY) {
        this.owner = owner;
        this.module = module;
        this.notifier = notifier;
        this.anchorX = anchorX;
        this.anchorY = anchorY;
        this.presets = ModulePresets.list(module);
    }

    @Override
    public Object owner() {
        return owner;
    }

    boolean isCapturingKeys() {
        return focused;
    }

    private void refresh() {
        presets = ModulePresets.list(module);
        scroll = Math.clamp(scroll, 0, Math.max(0, presets.size() - MAX_ROWS));
    }

    private float listHeight() {
        return Math.max(1, Math.min(MAX_ROWS, presets.size())) * ROW;
    }

    @Override
    public void render(GuiContext context, float open) {
        Renderer2D r = context.renderer;
        if (pendingDelete != null && System.currentTimeMillis() - pendingAt > CONFIRM_MS) pendingDelete = null;
        hits.clear();
        hitActions.clear();
        height = TITLE + FIELD + 8 + listHeight() + 8 + ROW + PADDING - 2;
        x = Math.min(anchorX + 8, context.screenWidth - WIDTH - 6);
        y = Math.max(6, Math.min(anchorY - 10, context.screenHeight - height - 6));

        float eased = Animation.easeOutCubic(open);
        float grow = Animation.easeOutBack(open);
        r.pushAlpha(Math.min(1, open * 1.8f));
        r.push();
        float s = 0.85f + 0.15f * grow;
        float px = Math.clamp(anchorX, x, x + WIDTH);
        float py = Math.clamp(anchorY, y, y + height);
        r.translate(px, py);
        r.scale(s, s);
        r.translate(-px, -py);
        r.shadow(x, y + 6, WIDTH, height, RADIUS, 18, Color.multiplyAlpha(0xB0000000, eased));
        r.rect(x, y, WIDTH, height, RADIUS, Theme.POPOVER);
        String title = Lang.tr("Presets") + "  ·  " + module.name;
        r.text(Theme.MEDIUM, Theme.MEDIUM.trim(title, Theme.LABEL_SIZE, WIDTH - PADDING * 2), x + PADDING + 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + TITLE / 2 + 1), Theme.LABEL_SIZE, Theme.TEXT);

        boolean allowed = context.hoverAllowed || isOver(context.mouseX, context.mouseY);
        allowed &= open > 0.9f;

        // name field + save / rename button
        float fy = y + TITLE;
        String action = renaming != null ? Lang.tr("Rename") : Lang.tr("Save as");
        float bw = Theme.MEDIUM.width(action, Theme.DESCRIPTION_SIZE) + 18;
        float fw = WIDTH - PADDING * 2 - bw - 6;
        float focus = context.animate(fieldFocus, focused ? 1 : 0, 1.5f);
        r.rect(x + PADDING, fy, fw, FIELD - 4, 6, Theme.FIELD);
        r.outline(x + PADDING, fy, fw, FIELD - 4, 6, 1, Color.lerp(Theme.FIELD_BORDER, context.theme.accent(0.8f), focus));
        float tx = x + PADDING + 7;
        float ty = Theme.textY(Theme.REGULAR, Theme.LABEL_SIZE, fy + (FIELD - 4) / 2);
        if (field.isEmpty() && !focused) {
            r.text(Theme.REGULAR, renaming != null ? Lang.tr("New name") : Lang.tr("Preset name"), tx, ty, Theme.LABEL_SIZE, Theme.MUTED);
        } else {
            String shown = field;
            while (Theme.REGULAR.width(shown, Theme.LABEL_SIZE) > fw - 16 && shown.length() > 1) shown = shown.substring(1);
            r.text(Theme.REGULAR, shown, tx, ty, Theme.LABEL_SIZE, Theme.TEXT);
            if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
                float cx = tx + Theme.REGULAR.width(shown, Theme.LABEL_SIZE) + 1;
                r.rect(cx, fy + 6, 1, FIELD - 16, context.theme.accent);
            }
        }
        hit(x + PADDING, fy, fw, FIELD - 4, () -> focused = true);
        button(context, r, "save", action, x + WIDTH - PADDING - bw, fy, bw, FIELD - 4, allowed, true, this::submit);

        // presets
        float ly = fy + FIELD + 4;
        r.rect(x + PADDING, ly - 2, WIDTH - PADDING * 2, 1, Theme.CARD_BORDER);
        ly += 4;
        if (presets.isEmpty()) {
            r.text(Theme.REGULAR, Lang.tr("No presets yet, name one and save"), x + PADDING + 2, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, ly + ROW / 2),
                Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }
        float shake = context.spring(nudge, 0, 700, 12);
        int end = Math.min(presets.size(), scroll + MAX_ROWS);
        for (int i = scroll; i < end; i++) {
            String name = presets.get(i);
            float rowY = ly + (i - scroll) * ROW;
            boolean over = allowed && context.mouseX >= x + 4 && context.mouseX < x + WIDTH - 4 && context.mouseY >= rowY && context.mouseY < rowY + ROW;
            float hover = context.animate(hovers.computeIfAbsent(name, k -> new Animation(0)), over ? 1 : 0, 1.3f);
            float shown = Animation.easeOutCubic(Animation.stagger(open, 0.1f + (i - scroll) * 0.04f, 0.5f));
            boolean deleting = name.equals(pendingDelete);
            r.push();
            r.translate((1 - shown) * 8 + (deleting ? shake : 0), 0);
            r.pushAlpha(shown);
            if (hover > 0.01f) r.rect(x + 4, rowY + 1, WIDTH - 8, ROW - 2, 7, Color.multiplyAlpha(0x08FFFFFF, hover));
            if (deleting) r.rect(x + 4, rowY + 1, WIDTH - 8, ROW - 2, 7, Color.multiplyAlpha(Theme.ERROR, 0.08f));
            float cy = rowY + ROW / 2;
            float right = x + WIDTH - PADDING;
            if (hover > 0.05f || deleting) {
                r.pushAlpha(Math.max(hover, deleting ? 1 : 0));
                right = link(context, r, "del:" + name, deleting ? Lang.tr("Sure?") : Lang.tr("Delete"), right, cy, allowed, true, () -> delete(name));
                right = link(context, r, "ren:" + name, Lang.tr("Rename"), right - 8, cy, allowed, false, () -> {
                    renaming = name;
                    field = name;
                    focused = true;
                });
                right = link(context, r, "cp:" + name, Lang.tr("Copy"), right - 8, cy, allowed, false, () -> copy(name));
                r.popAlpha();
                right -= 8;
            }
            float textX = x + PADDING + 2 + hover * 2;
            String label = Theme.MEDIUM.trim(name, Theme.LABEL_SIZE, right - textX);
            r.text(Theme.MEDIUM, label, textX, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, cy), Theme.LABEL_SIZE, Color.lerp(Theme.LABEL, Theme.TEXT, hover));
            r.popAlpha();
            r.pop();
            hit(x + 4, rowY, right - x - 4, ROW, () -> apply(name));
        }
        if (presets.size() > MAX_ROWS) {
            float track = listHeight();
            float thumb = track * MAX_ROWS / presets.size();
            float at = (track - thumb) * scroll / (presets.size() - MAX_ROWS);
            r.rect(x + WIDTH - 5, ly + at, 2, thumb, 1, Theme.TRACK);
        }

        // copy current / paste
        float by = ly + listHeight() + 4;
        r.rect(x + PADDING, by - 2, WIDTH - PADDING * 2, 1, Theme.CARD_BORDER);
        float half = (WIDTH - PADDING * 2 - 6) / 2;
        button(context, r, "copycur", Lang.tr("Copy current"), x + PADDING, by + 4, half, ROW - 4, allowed, false, () -> {
            String code = ModulePresets.export(module, null);
            if (code != null) Minecraft.getInstance().keyboardHandler.setClipboard(code);
            notifier.notify(Lang.format("Copied the settings of %s", module.name), false);
        });
        button(context, r, "paste", Lang.tr("Paste"), x + PADDING + half + 6, by + 4, half, ROW - 4, allowed, false, this::paste);

        r.pop();
        r.popAlpha();
    }

    private void hit(float hx, float hy, float w, float h, Runnable action) {
        hits.add(new float[] { hx, hy, w, h });
        hitActions.add(action);
    }

    private void button(GuiContext context, Renderer2D r, String id, String label, float bx, float by, float w, float h, boolean allowed, boolean accent, Runnable action) {
        boolean over = allowed && context.mouseX >= bx && context.mouseX < bx + w && context.mouseY >= by && context.mouseY < by + h;
        float hover = context.animate(buttonHovers.computeIfAbsent(id, k -> new Animation(0)), over ? 1 : 0, 1.4f);
        int fill = accent ? context.theme.accent(0.75f + 0.25f * hover) : Color.lerp(Theme.FIELD, 0x1AFFFFFF, hover);
        r.rect(bx, by, w, h, 6, fill);
        float tw = Theme.MEDIUM.width(label, Theme.DESCRIPTION_SIZE);
        r.text(Theme.MEDIUM, label, bx + (w - tw) / 2, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, by + h / 2), Theme.DESCRIPTION_SIZE,
            accent ? context.theme.onAccent() : Color.lerp(Theme.LABEL, Theme.TEXT, hover));
        hit(bx, by, w, h, action);
    }

    private float link(GuiContext context, Renderer2D r, String id, String label, float right, float cy, boolean allowed, boolean danger, Runnable action) {
        float w = Theme.MEDIUM.width(label, Theme.HINT_SIZE + 0.5f);
        float lx = right - w;
        boolean over = allowed && context.mouseX >= lx - 3 && context.mouseX < right + 3 && Math.abs(context.mouseY - cy) < 8;
        float hover = context.animate(buttonHovers.computeIfAbsent(id, k -> new Animation(0)), over ? 1 : 0, 1.6f);
        int base = danger ? Color.multiplyAlpha(Theme.ERROR, 0.75f) : Theme.MUTED;
        r.text(Theme.MEDIUM, label, lx, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE + 0.5f, cy), Theme.HINT_SIZE + 0.5f, Color.lerp(base, danger ? Theme.ERROR : Theme.TEXT, hover));
        hit(lx - 3, cy - 8, w + 6, 16, action);
        return lx;
    }

    private void submit() {
        String name = ModulePresets.cleanName(field);
        if (name.isEmpty()) {
            focused = true;
            nudge.kick(60);
            return;
        }
        if (renaming != null) {
            if (ModulePresets.rename(module, renaming, name)) notifier.notify(Lang.format("Renamed the preset to %s", name), false);
            else notifier.notify(Lang.tr("A preset with that name already exists"), true);
            renaming = null;
        } else {
            boolean replaced = ModulePresets.exists(module, name);
            if (ModulePresets.save(module, name)) notifier.notify(Lang.format(replaced ? "Updated the preset %s" : "Saved the preset %s", name), false);
            else notifier.notify(Lang.tr("Could not save the preset"), true);
        }
        field = "";
        focused = false;
        refresh();
    }

    private void apply(String name) {
        if (ModulePresets.apply(module, name)) {
            GuiPrefs.touch(module);
            notifier.notify(Lang.format("Applied the preset %s", name), false);
        }
    }

    private void delete(String name) {
        if (!name.equals(pendingDelete)) {
            pendingDelete = name;
            pendingAt = System.currentTimeMillis();
            nudge.kick(60);
            return;
        }
        pendingDelete = null;
        if (ModulePresets.delete(module, name)) notifier.notify(Lang.format("Deleted the preset %s", name), false);
        if (name.equals(renaming)) {
            renaming = null;
            field = "";
        }
        refresh();
    }

    private void copy(String name) {
        String code = ModulePresets.export(module, name);
        if (code == null) return;
        Minecraft.getInstance().keyboardHandler.setClipboard(code);
        notifier.notify(Lang.format("Copied the preset %s", name), false);
    }

    private void paste() {
        String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
        JsonObject json = ModulePresets.decode(clip);
        if (json == null) {
            notifier.notify(Lang.tr("The clipboard has no preset"), true);
            return;
        }
        String target = json.get("module").getAsString();
        if (!target.equalsIgnoreCase(module.name)) {
            notifier.notify(Lang.format("This preset is for %s", target), true);
            return;
        }
        ModulePresets.Import result = ModulePresets.importCode(module, clip, true);
        if (result == null) return;
        String name = ModulePresets.uniqueName(module, result.name() != null ? result.name() : Lang.tr("Imported"));
        ModulePresets.saveRaw(module, name, result.settings());
        GuiPrefs.touch(module);
        refresh();
        if (result.skipped().isEmpty()) notifier.notify(Lang.format("Pasted the preset as %s", name), false);
        else notifier.notify(Lang.format("Pasted as %s, skipped %d unknown", name, result.skipped().size()), false);
    }

    void keyPressed(int key, boolean control) {
        if (!focused) return;
        switch (key) {
            case InputConstants.KEY_ESCAPE -> {
                focused = false;
                renaming = null;
                field = "";
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> submit();
            case InputConstants.KEY_BACKSPACE -> {
                if (!field.isEmpty()) field = control ? "" : field.substring(0, field.offsetByCodePoints(field.length(), -1));
            }
            case InputConstants.KEY_V -> {
                if (control) {
                    String clip = Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]", " ");
                    field = ModulePresets.cleanName(field + clip);
                }
            }
            default -> {
            }
        }
    }

    void charTyped(int codepoint) {
        if (!focused || field.codePointCount(0, field.length()) >= ModulePresets.MAX_NAME) return;
        field += new String(Character.toChars(codepoint));
    }

    @Override
    public boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!isOver(mouseX, mouseY)) return false;
        scroll = Math.clamp(scroll - (int) Math.signum(amount), 0, Math.max(0, presets.size() - MAX_ROWS));
        return true;
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (!isOver(mouseX, mouseY)) return false;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;
        boolean wasFocused = focused;
        focused = false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            float[] h = hits.get(i);
            if (mouseX >= h[0] && mouseX < h[0] + h[2] && mouseY >= h[1] && mouseY < h[1] + h[3]) {
                Runnable action = hitActions.get(i);
                if (i == 1 && wasFocused) focused = true; // the save button keeps the field state for submit
                action.run();
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean isOver(float mouseX, float mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + height;
    }
}
