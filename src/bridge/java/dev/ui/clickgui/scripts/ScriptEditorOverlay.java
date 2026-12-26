package dev.ui.clickgui.scripts;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.scripting.ScriptManager;
import dev.scripting.ScriptManager.ScriptDiagnostic;
import dev.scripting.ScriptManager.ScriptResult;
import dev.scripting.ScriptManager.Status;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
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

/** The script editor; it covers the page area of the ClickGUI window (the sidebar stays). */
public final class ScriptEditorOverlay {
    private static final float PAD = 10;
    private static final float BAR = 38;
    private static final float STATUS = 18;
    private static final float ICON = 26;
    private static final float PROBLEM_ROW = 16;
    private static final int MAX_PROBLEMS = 6;
    private static final long CONFIRM_MS = 3000;
    static final int KT = 0xFFA97BFF;

    private final CodeEditor editor = new CodeEditor();
    private final Animation openAnim = new Animation(0);
    private final Animation dirtyAnim = new Animation(0);
    private final Animation statusAnim = new Animation(1);
    private final Animation problemsAnim = new Animation(0);
    private final Animation renameAnim = new Animation(0);
    private final Animation deleteAnim = new Animation(0);
    private final Map<String, Animation> hovers = new HashMap<>();
    private final Spring nudge = new Spring(0);
    private final Spring savePop = new Spring(0);
    private final List<float[]> hits = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private Notifier notifier = (message, error) -> { };
    private Runnable toggleConsole = () -> { };

    private boolean open;
    private float[] bounds = { 0, 0, 0, 0 };
    private @Nullable String name;
    private String savedText = "";
    private boolean dirty;
    private @Nullable Status lastStatus;
    private boolean renaming;
    private String renameText = "";
    private boolean pendingDelete;
    private long pendingAt;
    private boolean pendingClose;
    private long pendingCloseAt;
    private boolean problemsOpen;

    public void notifier(Notifier notifier) {
        this.notifier = notifier;
    }

    public void consoleToggle(Runnable toggle) {
        this.toggleConsole = toggle;
    }

    public boolean covers(float mx, float my) {
        return mx >= bounds[0] && mx < bounds[0] + bounds[2] && my >= bounds[1] && my < bounds[1] + bounds[3];
    }

    public boolean visible() {
        return open || openAnim.get() > 0.01f;
    }

    public boolean isOpen() {
        return open;
    }

    public @Nullable String script() {
        return open ? name : null;
    }

    private float[] from;

    /** Opens the editor growing out of {@code (fx, fy, fw, fh)}, the card that was clicked; it shrinks back there on close. */
    public void openFrom(String script, float fx, float fy, float fw, float fh) {
        from = new float[] { fx, fy, fw, fh };
        open(script);
    }

    public void open(String script) {
        name = script;
        String text = ScriptManager.get().read(script);
        savedText = text == null ? "" : text;
        editor.setText(savedText);
        editor.focus(true);
        open = true;
        renaming = false;
        pendingDelete = false;
        pendingClose = false;
        lastStatus = null;
    }

    public void close() {
        if (dirty && !pendingClose) {
            pendingClose = true;
            pendingCloseAt = System.currentTimeMillis();
            nudge.kick(60);
            notifier.notify(Lang.tr("Unsaved changes, close again to discard them"), true);
            return;
        }
        open = false;
        editor.focus(false);
        renaming = false;
    }

    private void save() {
        if (name == null) return;
        String text = editor.text();
        ScriptManager.get().save(name, text);
        savedText = text;
        pendingClose = false;
        savePop.kick(8);
    }

    private @Nullable ScriptResult result() {
        if (name == null) return null;
        try {
            return ScriptManager.get().result(name);
        } catch (Throwable e) {
            return null;
        }
    }

    static int statusColor(Status status) {
        return switch (status) {
            case OK -> 0xFF5BD68A;
            case ERROR -> Theme.ERROR;
            case COMPILING -> 0xFFF2C46B;
            case NOT_LOADED -> 0x80FFFFFF;
        };
    }

    static void spinner(Renderer2D r, float cx, float cy, float radius, float time, int color) {
        float start = (time * 360 * 1.4f) % 360;
        r.arc(cx, cy, radius, start, start + 250, 1.4f, color);
    }

    static void ktBadge(Renderer2D r, float x, float cy, int color) {
        r.rect(x, cy - 6.5f, 17, 13, 4, Color.multiplyAlpha(color, 0.18f));
        r.text(Theme.BOLD, "kt", x + 8.5f - Theme.BOLD.width("kt", 8) / 2, Theme.textY(Theme.BOLD, 8, cy), 8, color);
    }

    public void render(GuiContext context, float ax, float ay, float aw, float ah) {
        float t = context.animate(openAnim, open ? 1 : 0, 1.3f);
        if (t <= 0.01f || name == null) return;
        Renderer2D r = context.renderer;
        hits.clear();
        actions.clear();
        long now = System.currentTimeMillis();
        if (pendingDelete && now - pendingAt > CONFIRM_MS) pendingDelete = false;
        if (pendingClose && now - pendingCloseAt > CONFIRM_MS) pendingClose = false;
        bounds = new float[] { ax, ay, aw, ah };

        float e = Animation.easeInOutCubic(Animation.clamp01(t));
        float[] src = from != null ? from : new float[] { ax + aw * 0.1f, ay + ah * 0.1f, aw * 0.8f, ah * 0.8f };
        float gx = Animation.lerp(src[0], ax, e);
        float gy = Animation.lerp(src[1], ay, e);
        float gw = Animation.lerp(src[2], aw, e);
        float gh = Animation.lerp(src[3], ah, e);
        float radius = Animation.lerp(10, 0, e);
        float corner = Animation.lerp(10, 15, e);
        r.pushAlpha(Animation.clamp01(t * 3f));
        r.rect(gx, gy, gw, gh, radius, corner, corner, radius, 0xFF09090C);
        r.popAlpha();
        r.pushClip(gx, gy, gw, gh, radius, corner, corner, radius);
        r.pushAlpha(Animation.clamp01((t - 0.45f) / 0.55f));
        r.push();
        r.translate(0, (1 - e) * 8);

        float x = ax + PAD;
        float y = ay + PAD;
        float w = aw - PAD * 2;
        float h = ah - PAD * 2;
        boolean allowed = context.hoverAllowed && t > 0.9f;
        dirty = !editor.text().equals(savedText);
        ScriptResult result = result();
        Status status = result == null ? Status.NOT_LOADED : result.status();
        if (status != lastStatus) {
            lastStatus = status;
            statusAnim.set(0);
        }
        List<ScriptDiagnostic> problems = result == null ? List.of() : result.diagnostics();
        int errors = 0;
        int warnings = 0;
        for (ScriptDiagnostic d : problems) {
            if ("ERROR".equalsIgnoreCase(d.severity())) errors++;
            else warnings++;
        }

        // ---- top bar: file tab + icon buttons ----
        float cy = y + BAR / 2;
        float shake = context.spring(nudge, 0, 700, 12);
        float tx = x + 4 + shake;
        String title = renaming ? renameText : name;
        float titleW = Math.max(renaming ? 120 : 0, Theme.BOLD.width(title, Theme.NAME_SIZE));
        float d = context.animate(dirtyAnim, dirty ? 1 : 0, 1.6f);
        float rn = context.animate(renameAnim, renaming ? 1 : 0, 1.8f);
        if (rn > 0.01f) {
            r.rect(tx - 5, cy - 10, titleW + 10, 20, 5, Color.multiplyAlpha(Theme.FIELD, rn));
            r.outline(tx - 5, cy - 10, titleW + 10, 20, 5, 1, context.theme.accent(0.7f * rn));
        }
        r.text(Theme.BOLD, title, tx, Theme.textY(Theme.BOLD, Theme.NAME_SIZE, cy), Theme.NAME_SIZE, Theme.TEXT);
        if (renaming && (now / 500) % 2 == 0) r.rect(tx + Theme.BOLD.width(title, Theme.NAME_SIZE) + 1, cy - 6, 1, 12, context.theme.accent);
        if (!renaming) hit(tx - 5, cy - 10, titleW + 10, 20, () -> {
            renaming = true;
            renameText = name;
        });
        float after = tx + titleW + 8;
        if (d > 0.01f) {
            float pulse = pendingClose ? 1 + 0.45f * (float) Math.abs(Math.sin(context.time * 8)) : 1;
            r.circle(after + 3, cy, 3 * Animation.easeOutBack(d) * pulse, pendingClose ? Theme.ERROR : Theme.TEXT_80);
            after += 6 + 8 * d;
        }
        float right = x + w;
        right = iconButton(context, r, "close", pendingClose ? Lang.tr("Discard changes?") : Lang.tr("Close"),
            pendingClose ? Lang.tr("Click again to close without saving") : Lang.tr("Back to the script cards, Esc"), right, cy, allowed, pendingClose ? 4 : 0,
            (bx, by) -> Icons.cross(r, bx, by, 6, pendingClose ? Theme.ERROR : Theme.LABEL), this::close);
        right = iconButton(context, r, "delete", pendingDelete ? Lang.tr("Click again to delete") : Lang.tr("Delete"), Lang.tr("Removes the script file"), right - 4, cy,
            allowed, 2, (bx, by) -> r.icon(IconFont.TRASH, bx, by, 12, Theme.ERROR), this::delete);
        right = iconButton(context, r, "console", Lang.tr("Console"), Lang.tr("Logs, compile results and errors"), right - 4, cy, allowed, 0,
            (bx, by) -> r.text(Theme.BOLD, ">_", bx - Theme.BOLD.width(">_", 9.5f) / 2, Theme.textY(Theme.BOLD, 9.5f, by), 9.5f, Theme.LABEL), toggleConsole);
        right = iconButton(context, r, "reload", Lang.tr("Reload"), Lang.tr("Compiles the saved file again"), right - 4, cy, allowed, 0,
            (bx, by) -> r.icon(IconFont.LUM_REFRESH, bx, by, 12, Theme.LABEL), () -> ScriptManager.get().reload(name));
        float pop = context.spring(savePop, 0, 500, 14);
        iconButton(context, r, "save", Lang.tr("Save"), Lang.tr("Saves and reloads, Ctrl+S"), right - 4, cy, allowed, dirty ? 3 : 0,
            (bx, by) -> {
                r.push();
                r.scale(1, 1);
                Icons.disk(r, bx, by, 11 + pop * 0.15f, dirty ? context.theme.onAccent() : Theme.LABEL);
                r.pop();
            }, this::save);


        // ---- problems panel (collapsible) ----
        int rows = Math.min(MAX_PROBLEMS, problems.size());
        float target = problems.isEmpty() || !problemsOpen ? 0 : 22 + rows * PROBLEM_ROW + 4;
        float ph = context.animate(problemsAnim, target, 1.5f);
        float editorY = y + BAR + 6;
        float editorH = ay + ah - STATUS - editorY - (ph > 0.5f ? ph : 0);
        editor.setDiagnostics(problems);
        editor.render(context, ax, editorY, aw, editorH, 1);

        if (ph > 0.5f) {
            float py = editorY + editorH;
            r.pushClip(x, py, w, ph);
            r.rect(x, py, w, Math.max(ph, 22), 8, 0x1A000000);
            r.outline(x, py, w, Math.max(ph, 22), 8, 1, Theme.CARD_BORDER);
            boolean overHead = allowed && context.isHovered(x, py, w, 22);
            float hv = context.animate(hovers.computeIfAbsent("problems", k -> new Animation(0)), overHead ? 1 : 0, 1.5f);
            Icons.chevron(r, x + 12, py + 11, 6, problemsOpen ? 1 : 0, Color.lerp(Theme.MUTED, Theme.TEXT, hv));
            r.text(Theme.MEDIUM, Lang.tr("Problems"), x + 22, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, py + 11), Theme.DESCRIPTION_SIZE, Theme.LABEL);
            String count = String.valueOf(problems.size());
            float bx = x + 22 + Theme.MEDIUM.width(Lang.tr("Problems"), Theme.DESCRIPTION_SIZE) + 6;
            r.rect(bx, py + 5, Theme.MEDIUM.width(count, 8.5f) + 10, 12, 6, Color.multiplyAlpha(errors > 0 ? Theme.ERROR : 0xFFF2C46B, 0.2f));
            r.text(Theme.MEDIUM, count, bx + 5, Theme.textY(Theme.MEDIUM, 8.5f, py + 11), 8.5f, errors > 0 ? Theme.ERROR : 0xFFF2C46B);
            hit(x, py, w, 22, () -> problemsOpen = !problemsOpen);
            for (int i = 0; i < rows; i++) {
                ScriptDiagnostic p = problems.get(i);
                float ry = py + 22 + i * PROBLEM_ROW;
                boolean error = "ERROR".equalsIgnoreCase(p.severity());
                int color = error ? Theme.ERROR : 0xFFF2C46B;
                boolean over = allowed && context.mouseX >= x + 4 && context.mouseX < x + w - 4 && context.mouseY >= ry && context.mouseY < ry + PROBLEM_ROW;
                float rv = context.animate(hovers.computeIfAbsent("p" + i, k -> new Animation(0)), over ? 1 : 0, 1.5f);
                if (rv > 0.01f) r.rect(x + 4, ry, w - 8, PROBLEM_ROW, 4, Color.multiplyAlpha(0x0CFFFFFF, rv));
                r.circle(x + 14, ry + PROBLEM_ROW / 2, 2.2f, color);
                String where = p.line() > 0 ? p.line() + ":" + p.column() : "—";
                r.text(Theme.MEDIUM, where, x + 22 + rv * 2, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, ry + PROBLEM_ROW / 2), Theme.DESCRIPTION_SIZE, color);
                String msg = Theme.REGULAR.trim(p.message().replace('\n', ' '), Theme.DESCRIPTION_SIZE, w - 80);
                r.text(Theme.REGULAR, msg, x + 62 + rv * 2, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, ry + PROBLEM_ROW / 2), Theme.DESCRIPTION_SIZE, Theme.TEXT_80);
                if (over) context.tooltip(where, p.message());
                int line = p.line();
                int column = p.column();
                if (problemsOpen) hit(x + 4, ry, w - 8, PROBLEM_ROW, () -> editor.goTo(line - 1, column - 1));
            }
            r.popClip();
        }

        // ---- status bar: a slim strip flush with the bottom, IntelliJ style ----
        float sy = ay + ah - STATUS;
        float scy = sy + STATUS / 2;
        float fs = 8.5f;
        int muted = Theme.MUTED;
        // left: the script status
        float lx = ax + 14;
        int stColor = statusColor(status);
        String stText = switch (status) {
            case OK -> Lang.tr("loaded");
            case ERROR -> Lang.tr("error");
            case COMPILING -> Lang.tr("compiling");
            case NOT_LOADED -> Lang.tr("not loaded");
        };
        float si = Animation.easeOutCubic(statusAnim.get());
        r.pushAlpha(si);
        if (status == Status.COMPILING) spinner(r, lx, scy, 3.2f, context.time, stColor);
        r.text(Theme.MEDIUM, stText, (status == Status.COMPILING ? lx + 7 : lx - 2) + (1 - si) * 4, Theme.textY(Theme.MEDIUM, fs, scy), fs, status == Status.NOT_LOADED ? muted : stColor);
        r.popAlpha();
        // right: Kotlin, UTF-8, LF, caret, inspections, compile state (right to left)
        float rx = ax + aw - 12;
        String caret = (editor.caretLine() + 1) + ":" + (editor.caretColumn() + 1);
        rx -= Theme.REGULAR.width(caret, fs);
        r.text(Theme.REGULAR, caret, rx, Theme.textY(Theme.REGULAR, fs, scy), fs, muted);
        rx -= 14;
        String count = errors > 0 ? String.valueOf(errors) : "";
        float cw = errors > 0 ? Theme.MEDIUM.width(count, fs) + 4 : 0;
        float iconW = 10 + cw;
        float ix = rx - iconW;
        boolean overInspect = allowed && context.mouseX >= ix - 4 && context.mouseX < rx + 4 && context.mouseY >= sy && context.mouseY < sy + STATUS;
        float iv = context.animate(hovers.computeIfAbsent("inspect", k -> new Animation(0)), overInspect ? 1 : 0, 1.6f);
        if (iv > 0.01f) r.rect(ix - 4, sy + 3, iconW + 8, STATUS - 6, 4, Color.multiplyAlpha(0x14FFFFFF, iv));
        if (errors > 0) {
            r.icon(IconFont.HUD_CROSS, ix + 5, scy, 9, Theme.ERROR);
            r.text(Theme.MEDIUM, count, ix + 12, Theme.textY(Theme.MEDIUM, fs, scy), fs, Theme.ERROR);
        } else {
            r.icon(IconFont.HUD_CHECK, ix + 5, scy, 9, 0xFF5BD68A);
        }
        if (overInspect) context.tooltip(Lang.tr("Problems"), errors > 0 ? Lang.format("%d errors", errors) : Lang.tr("No problems found"));
        hit(ix - 4, sy, iconW + 8, STATUS, () -> problemsOpen = !problemsOpen);
        rx = ix - 14;
        context.animate(statusAnim, 1, 1.2f);

        r.pop();
        r.popAlpha();
        r.popClip();
    }

    private interface Glyph {
        void draw(float cx, float cy);
    }

    /** kind: 0 normal, 2 danger, 3 accent. Returns the left edge. */
    private float iconButton(GuiContext context, Renderer2D r, String id, String tip, String text, float right, float cy, boolean allowed, int kind, Glyph glyph, Runnable action) {
        float bx = right - ICON;
        float by = cy - ICON / 2;
        boolean over = allowed && context.mouseX >= bx && context.mouseX < bx + ICON && context.mouseY >= by && context.mouseY < by + ICON;
        float hv = context.animate(hovers.computeIfAbsent(id, k -> new Animation(0)), over ? 1 : 0, 1.5f);
        if (over) context.tooltip(tip, text);
        float danger = kind == 2 ? context.animate(deleteAnim, pendingDelete ? 1 : 0, 1.6f) : 0;
        int fill = switch (kind) {
            case 3 -> context.theme.accent(0.75f + 0.25f * hv);
            case 2 -> Color.lerp(Color.multiplyAlpha(0x14FFFFFF, hv), Color.multiplyAlpha(Theme.ERROR, 0.3f), Math.max(danger, hv * 0.4f));
            case 4 -> Color.multiplyAlpha(Theme.ERROR, 0.25f + 0.1f * hv);
            default -> Color.multiplyAlpha(0x1CFFFFFF, hv);
        };
        float s = 1 + hv * 0.06f;
        r.push();
        r.translate(bx + ICON / 2, cy);
        r.scale(s, s);
        r.translate(-(bx + ICON / 2), -cy);
        r.rect(bx, by, ICON, ICON, 8, fill);
        glyph.draw(bx + ICON / 2, cy);
        r.pop();
        hit(bx, by, ICON, ICON, action);
        return bx;
    }

    private void hit(float hx, float hy, float w, float h, Runnable action) {
        hits.add(new float[] { hx, hy, w, h });
        actions.add(action);
    }

    private void openFolder() {
        try {
            com.mojang.blaze3d.Blaze3D.openPath(ScriptManager.get().dir());
        } catch (Throwable e) {
            notifier.notify(Lang.tr("Could not open the folder"), true);
        }
    }

    private void delete() {
        if (name == null) return;
        if (!pendingDelete) {
            pendingDelete = true;
            pendingAt = System.currentTimeMillis();
            nudge.kick(60);
            return;
        }
        pendingDelete = false;
        String n = name;
        if (ScriptManager.get().delete(n)) notifier.notify(Lang.format("Deleted %s", n), false);
        savedText = editor.text();
        open = false;
        editor.focus(false);
    }

    private void submitRename() {
        String to = renameText.strip();
        if (name == null || to.isEmpty()) {
            nudge.kick(60);
            return;
        }
        if (to.equals(name)) {
            renaming = false;
            return;
        }
        if (ScriptManager.get().rename(name, to)) {
            boolean wasDirty = dirty;
            String text = editor.text();
            name = to;
            savedText = wasDirty ? ScriptManager.get().read(to) : text;
            editor.focus(true);
            renaming = false;
            notifier.notify(Lang.format("Renamed to %s", to), false);
        } else {
            nudge.kick(60);
            notifier.notify(Lang.tr("That name is taken or not allowed"), true);
        }
    }

    // ---- input ----

    public void mouseClicked(float mx, float my, int button) {
        boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                float[] h = hits.get(i);
                if (mx >= h[0] && mx < h[0] + h[2] && my >= h[1] && my < h[1] + h[3]) {
                    actions.get(i).run();
                    return;
                }
            }
        }
        if (renaming) submitRename();
        editor.mouseClicked(mx, my, button, shift);
    }

    public void mouseReleased() {
        editor.mouseReleased();
    }

    public void mouseScrolled(float mx, float my, double amount) {
        boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        editor.mouseScrolled(mx, my, amount, shift);
    }

    public void keyPressed(int key, boolean control, boolean shift) {
        if (!open) return;
        if (renaming) {
            switch (key) {
                case InputConstants.KEY_ESCAPE -> renaming = false;
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> submitRename();
                case InputConstants.KEY_BACKSPACE -> {
                    if (!renameText.isEmpty()) renameText = control ? "" : renameText.substring(0, renameText.length() - 1);
                }
                case InputConstants.KEY_V -> {
                    if (control) renameText = (renameText + Minecraft.getInstance().keyboardHandler.getClipboard()).replaceAll("[^\\p{L}\\p{N}_\\- ]", "");
                }
                default -> {
                }
            }
            if (renameText.length() > 64) renameText = renameText.substring(0, 64);
            return;
        }
        if (control && key == InputConstants.KEY_S) {
            save();
            return;
        }
        if (key == InputConstants.KEY_ESCAPE && !editor.focused()) {
            close();
            return;
        }
        if (editor.focused()) {
            editor.keyPressed(key, control, shift, this::save);
            return;
        }
        if (key == InputConstants.KEY_ESCAPE) close();
    }

    public void charTyped(int codepoint) {
        if (!open) return;
        if (renaming) {
            String s = new String(Character.toChars(codepoint));
            if (s.matches("[\\p{L}\\p{N}_\\- ]") && renameText.length() < 64) renameText += s;
            return;
        }
        editor.charTyped(codepoint);
    }
}
