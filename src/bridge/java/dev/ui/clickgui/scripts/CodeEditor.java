package dev.ui.clickgui.scripts;

import com.mojang.blaze3d.platform.InputConstants;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.Font;
import dev.lib.Color;
import dev.scripting.ScriptManager.ScriptDiagnostic;
import dev.ui.kit.Animation;
import dev.ui.kit.GuiContext;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A multi-line Kotlin code editor drawn with Renderer2D on a fixed-advance grid. */
final class CodeEditor {
    private static final Font FONT = dev.gfx.canvas.font.Fonts.MONO;
    private static final float SIZE = 9.5f;
    private static final float LINE = 13;
    private static final float PAD = 6;
    private static final String INDENT = "    ";
    private static final int MAX_UNDO = 300;

    private static final Set<String> KEYWORDS = Set.of(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else", "when", "for", "while", "do", "return",
        "break", "continue", "in", "is", "as", "null", "true", "false", "this", "super", "try", "catch", "finally", "throw", "typealias",
        "private", "public", "internal", "protected", "override", "open", "abstract", "data", "enum", "sealed", "companion", "lateinit",
        "const", "inline", "suspend", "operator", "infix", "by", "get", "set", "init", "constructor", "it", "vararg", "out", "where");

    /** Completion kinds, drawn as a tinted glyph in a small rounded square. */
    enum Kind {
        FUNCTION(dev.gfx.canvas.font.IconFont.KIND_FUNCTION, 0xFFB48CFF), PROPERTY(dev.gfx.canvas.font.IconFont.KIND_VARIABLE, 0xFF7CB7FF),
        KEYWORD(dev.gfx.canvas.font.IconFont.KIND_KEYWORD, 0xFFC792EA), TYPE(dev.gfx.canvas.font.IconFont.KIND_CLASS, 0xFFF2B37B),
        HANDLER(dev.gfx.canvas.font.IconFont.HUD_BOLT, 0xFFF2C46B), SNIPPET(dev.gfx.canvas.font.IconFont.KIND_SNIPPET, 0xFF9AA4B2);

        final dev.gfx.canvas.Icon icon;
        final int color;

        Kind(dev.gfx.canvas.Icon icon, int color) {
            this.icon = icon;
            this.color = color;
        }
    }

    private static final Set<String> SNIPPETS = Set.of("module", "every", "after", "hud");
    private static final Set<String> PROPERTIES = Set.of("mc", "player", "playerOrNull", "level", "levelOrNull", "inGame", "self", "enabled", "partialTicks",
        "mouseX", "mouseY", "selected", "mainHand", "offhand", "busy", "friends", "baritoneActive", "accent", "editing", "appear", "centerY", "title", "dim",
        "rotations", "inventory");

    static Kind kindOf(String word) {
        if (KEYWORDS.contains(word)) return Kind.KEYWORD;
        if (SNIPPETS.contains(word)) return Kind.SNIPPET;
        if (word.length() > 2 && word.startsWith("on") && Character.isUpperCase(word.charAt(2))) return Kind.HANDLER;
        if (PROPERTIES.contains(word)) return Kind.PROPERTY;
        if (Character.isUpperCase(word.charAt(0))) return Kind.TYPE;
        return Kind.FUNCTION;
    }

    static final String[] COMPLETIONS = {
        // the DSL of dev.scripting.api (ScriptApi.kt)
        "module", "onTick", "onRender2D", "onRender3D", "onEnable", "onDisable", "onChat", "onPacketReceive", "onPacketSend", "cancel",
        "number", "bool", "mode", "text", "color", "keybind", "visible", "isDown", "partialTicks", "mouseX", "mouseY",
        "self", "enabled", "disableSelf", "toggleSelf", "every", "after",
        "mc", "player", "playerOrNull", "level", "levelOrNull", "inGame",
        "chat", "info", "success", "warn", "error", "say", "sendCommand", "command", "notify", "log",
        "rotate", "lookAt", "rotationTo", "stopRotation", "rotations",
        "inventory", "findHotbar", "find", "count", "select", "selected", "mainHand", "offhand", "swap", "toOffhand", "busy",
        "moduleByName", "enable", "disable", "toggle", "isEnabled",
        "friends", "isFriend", "addFriend", "removeFriend",
        "baritone", "baritoneGoto", "baritoneCommand", "baritoneStop", "baritoneActive",
        "accent", "accentAt", "rgb", "withAlpha", "isKeyDown", "label", "box", "glow", "ring",
        "modules", "setting", "bindKey", "presets", "preset", "block", "unblock", "suppress", "auraTarget", "isAttacking",
        "onModuleToggle", "onJoin", "onLeave", "onDeath", "onRespawn", "onDimensionChange", "onDamage", "onAttack", "onBlockBreak", "onBlockPlace",
        "onInventoryChange", "onContainerOpen", "onContainerClose", "findBlocks", "entities", "players", "nearestPlayer", "crosshair",
        "lookingAtEntity", "lookingAtBlock", "raycast", "blockAt", "attack", "placeBlock", "breakBlock", "mineBlock", "useItem", "clickSlot",
        "quickMoveSlot", "dropSlot", "dropItem", "velocity", "setVelocity", "jump", "sprint", "sneak", "press", "hold", "openScreen", "label",
        "button", "toggle", "field", "list", "space", "close", "onClosed", "sound", "vanillaSound", "gradientRect", "horizontalGradient",
        "glowRect", "image", "textAt", "nameTag", "line", "tracer", "fillBlock", "outlineBox", "storage", "http", "files", "clipboard",
        "Import", "Permissions", "Direction", "Blocks", "SoundEvents",
        "hud", "showWhen", "title", "dim", "icon", "bar", "textWidth", "editing", "appear", "centerY", "HudStyle",
        "Category", "Items", "BlockPos", "Vec3", "AABB", "Player", "Entity", "InputConstants", "Theme", "Notifications",
        "fun", "val", "var", "if", "else", "when", "for", "while", "return", "true", "false", "null", "override", "private", "object"
    };

    private static final int C_TEXT = 0xFFD6D6DE;
    private static final int C_KEYWORD = 0xFFC792EA;
    private static final int C_STRING = 0xFFA5D6A7;
    private static final int C_NUMBER = 0xFFF2B37B;
    private static final int C_COMMENT = 0xFF6B7280;
    private static final int C_ANNOTATION = 0xFFE5C07B;
    private static final int C_CALL = 0xFF82AAFF;

    private record Snapshot(String text, int line, int col) {}

    private List<String> lines = new ArrayList<>(List.of(""));
    private int[] states = new int[1];
    private int line;
    private int col;
    private int anchorLine = -1;
    private int anchorCol;
    private int preferredCol = -1;
    private final Deque<Snapshot> undo = new ArrayDeque<>();
    private final Deque<Snapshot> redo = new ArrayDeque<>();
    private long lastEditAt;
    private int lastEditKind;

    private boolean focused;
    private boolean dragging;
    private boolean draggingBar;
    private float barGrab;
    private float scrollY;
    private float scrollX;
    private final Animation smoothY = new Animation(0);
    private final Animation smoothX = new Animation(0);
    private final Animation caretX = new Animation(0);
    private final Animation caretY = new Animation(0);
    private final Animation focusAnim = new Animation(0);
    private final Animation selectionAnim = new Animation(0);
    private final Animation tipAnim = new Animation(0);
    private final Animation completionAnim = new Animation(0);
    private long caretMovedAt;
    private long lastClickAt;
    private int clickCount;

    private List<String> completions = List.of();
    private int completionIndex;
    private boolean completionOpen;
    private @Nullable String tipText;
    private float tipX;
    private float tipY;

    private float x;
    private float y;
    private float w;
    private float h;
    private float cell = 6;
    private float gutter = 30;
    private List<ScriptDiagnostic> diagnostics = List.of();

    // ---- text model ----

    String text() {
        return String.join("\n", lines);
    }

    void setText(String text) {
        lines = new ArrayList<>(List.of(text.replace("\r\n", "\n").replace("\r", "\n").replace("\t", INDENT).split("\n", -1)));
        line = 0;
        col = 0;
        anchorLine = -1;
        undo.clear();
        redo.clear();
        scrollX = scrollY = 0;
        smoothY.set(0);
        smoothX.set(0);
        completionOpen = false;
        rehighlight();
    }

    void setDiagnostics(List<ScriptDiagnostic> diagnostics) {
        this.diagnostics = diagnostics == null ? List.of() : diagnostics;
    }

    void goTo(int targetLine, int targetCol) {
        line = Math.clamp(targetLine, 0, lines.size() - 1);
        col = Math.clamp(targetCol, 0, lines.get(line).length());
        anchorLine = -1;
        focused = true;
        scrollY = Math.max(0, line * LINE - h / 3);
        moved();
    }

    int caretLine() {
        return line;
    }

    int caretColumn() {
        return col;
    }

    int lineCount() {
        return lines.size();
    }

    boolean focused() {
        return focused;
    }

    void focus(boolean value) {
        focused = value;
        if (!value) {
            dragging = false;
            completionOpen = false;
        }
    }

    private void snapshot(int kind) {
        long now = System.currentTimeMillis();
        if (kind != 0 && kind == lastEditKind && now - lastEditAt < 700 && !undo.isEmpty()) {
            lastEditAt = now;
            return;
        }
        lastEditKind = kind;
        lastEditAt = now;
        undo.push(new Snapshot(text(), line, col));
        while (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
    }

    private void restore(Snapshot s) {
        lines = new ArrayList<>(List.of(s.text().split("\n", -1)));
        line = Math.min(s.line(), lines.size() - 1);
        col = Math.min(s.col(), lines.get(line).length());
        anchorLine = -1;
        rehighlight();
        moved();
    }

    private void undo() {
        if (undo.isEmpty()) return;
        redo.push(new Snapshot(text(), line, col));
        restore(undo.pop());
        lastEditKind = 0;
    }

    private void redo() {
        if (redo.isEmpty()) return;
        undo.push(new Snapshot(text(), line, col));
        restore(redo.pop());
        lastEditKind = 0;
    }

    private boolean hasSelection() {
        return anchorLine >= 0 && (anchorLine != line || anchorCol != col);
    }

    /** {startLine, startCol, endLine, endCol} */
    private int[] selection() {
        boolean before = anchorLine < line || anchorLine == line && anchorCol < col;
        return before ? new int[] { anchorLine, anchorCol, line, col } : new int[] { line, col, anchorLine, anchorCol };
    }

    private String selectedText() {
        if (!hasSelection()) return "";
        int[] s = selection();
        if (s[0] == s[2]) return lines.get(s[0]).substring(s[1], s[3]);
        StringBuilder b = new StringBuilder(lines.get(s[0]).substring(s[1]));
        for (int i = s[0] + 1; i < s[2]; i++) b.append('\n').append(lines.get(i));
        b.append('\n').append(lines.get(s[2]), 0, s[3]);
        return b.toString();
    }

    private void deleteSelection() {
        if (!hasSelection()) return;
        int[] s = selection();
        String head = lines.get(s[0]).substring(0, s[1]);
        String tail = lines.get(s[2]).substring(s[3]);
        for (int i = s[2]; i > s[0]; i--) lines.remove(i);
        lines.set(s[0], head + tail);
        line = s[0];
        col = s[1];
        anchorLine = -1;
    }

    private void insert(String text) {
        deleteSelection();
        String[] parts = text.replace("\r\n", "\n").replace("\r", "\n").replace("\t", INDENT).split("\n", -1);
        String current = lines.get(line);
        String head = current.substring(0, col);
        String tail = current.substring(col);
        if (parts.length == 1) {
            lines.set(line, head + parts[0] + tail);
            col += parts[0].length();
        } else {
            lines.set(line, head + parts[0]);
            for (int i = 1; i < parts.length; i++) lines.add(line + i, parts[i]);
            line += parts.length - 1;
            col = parts[parts.length - 1].length();
            lines.set(line, lines.get(line) + tail);
        }
        rehighlight();
        moved();
    }

    private void moved() {
        caretMovedAt = System.currentTimeMillis();
        preferredCol = -1;
        ensureVisible();
    }

    // ---- highlighting: state 0 normal, 1 inside block comment, 2 inside raw string ----

    private void rehighlight() {
        states = new int[lines.size() + 1];
        int state = 0;
        for (int i = 0; i < lines.size(); i++) {
            states[i] = state;
            state = scan(lines.get(i), state, null);
        }
        states[lines.size()] = state;
    }

    private interface Sink {
        void run(int from, int to, int color);
    }

    private static int scan(String s, int state, @Nullable Sink sink) {
        int i = 0;
        int n = s.length();
        while (i < n) {
            int start = i;
            if (state == 1) {
                int end = s.indexOf("*/", i);
                i = end < 0 ? n : end + 2;
                if (end >= 0) state = 0;
                if (sink != null) sink.run(start, i, C_COMMENT);
                continue;
            }
            if (state == 2) {
                int end = s.indexOf("\"\"\"", i);
                i = end < 0 ? n : end + 3;
                if (end >= 0) state = 0;
                if (sink != null) sink.run(start, i, C_STRING);
                continue;
            }
            char c = s.charAt(i);
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                if (sink != null) sink.run(i, n, C_COMMENT);
                return state;
            }
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                state = 1;
                i += 2;
                if (sink != null) sink.run(start, i, C_COMMENT);
                continue;
            }
            if (s.startsWith("\"\"\"", i)) {
                state = 2;
                i += 3;
                if (sink != null) sink.run(start, i, C_STRING);
                continue;
            }
            if (c == '"' || c == '\'') {
                i++;
                while (i < n && s.charAt(i) != c) i += s.charAt(i) == '\\' ? 2 : 1;
                i = Math.min(n, i + 1);
                if (sink != null) sink.run(start, i, C_STRING);
                continue;
            }
            if (c == '@' && i + 1 < n && Character.isJavaIdentifierStart(s.charAt(i + 1))) {
                i++;
                while (i < n && Character.isJavaIdentifierPart(s.charAt(i))) i++;
                if (sink != null) sink.run(start, i, C_ANNOTATION);
                continue;
            }
            if (Character.isDigit(c)) {
                while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '.' || s.charAt(i) == '_')) i++;
                if (sink != null) sink.run(start, i, C_NUMBER);
                continue;
            }
            if (Character.isJavaIdentifierStart(c)) {
                while (i < n && Character.isJavaIdentifierPart(s.charAt(i))) i++;
                String word = s.substring(start, i);
                int color = KEYWORDS.contains(word) ? C_KEYWORD : i < n && (s.charAt(i) == '(' || s.charAt(i) == '{') ? C_CALL
                    : Character.isUpperCase(c) ? C_ANNOTATION : C_TEXT;
                if (sink != null) sink.run(start, i, color);
                continue;
            }
            i++;
            if (sink != null) sink.run(start, i, C_TEXT);
        }
        return state;
    }

    // ---- geometry ----

    private int visibleLines() {
        return Math.max(1, (int) ((h - PAD * 2) / LINE));
    }

    private float contentHeight() {
        return lines.size() * LINE + PAD * 2;
    }

    private float textLeft() {
        return x + gutter + 8;
    }

    private void clampScroll() {
        scrollY = Math.clamp(scrollY, 0, Math.max(0, contentHeight() - h + LINE * 3));
        scrollX = Math.max(0, scrollX);
    }

    private void ensureVisible() {
        float top = line * LINE;
        if (top < scrollY) scrollY = top;
        if (top + LINE > scrollY + h - PAD * 2) scrollY = top + LINE - (h - PAD * 2);
        float cx = col * cell;
        float width = w - gutter - 8 - PAD * 2 - 8;
        if (cx < scrollX) scrollX = Math.max(0, cx - cell * 8);
        if (cx > scrollX + width) scrollX = cx - width + cell * 8;
        clampScroll();
    }

    private int lineAt(float my) {
        return Math.clamp((int) Math.floor((my - y - PAD + smoothY.get()) / LINE), 0, lines.size() - 1);
    }

    private int colAt(int l, float mx) {
        return Math.clamp(Math.round((mx - textLeft() + smoothX.get()) / cell), 0, lines.get(l).length());
    }

    boolean contains(float mx, float my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---- render ----

    void render(GuiContext context, float x, float y, float w, float h, float appear) {
        Renderer2D r = context.renderer;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        cell = FONT.width("0", SIZE);
        gutter = Math.max(3, String.valueOf(lines.size()).length()) * cell + 14;

        if (dragging) {
            int l = lineAt(context.mouseY);
            int c = colAt(l, context.mouseX);
            if (l != line || c != col) {
                line = l;
                col = c;
                caretMovedAt = System.currentTimeMillis();
                if (context.mouseY < y + PAD) scrollY -= LINE * 0.5f;
                if (context.mouseY > y + h - PAD) scrollY += LINE * 0.5f;
                clampScroll();
            }
        }
        if (draggingBar) {
            float track = h - 8;
            float thumb = Math.max(24, track * Math.min(1, h / contentHeight()));
            float max = Math.max(1, contentHeight() - h + LINE * 3);
            scrollY = (context.mouseY - barGrab - y - 4) / Math.max(1, track - thumb) * max;
            clampScroll();
        }

        float sy = context.animate(smoothY, scrollY, 1.6f);
        float sx = context.animate(smoothX, scrollX, 1.6f);
        float focus = context.animate(focusAnim, focused ? 1 : 0, 1.4f);

        r.rect(x, y, w, h, 0xFF09090C);
        r.rect(x, y, gutter + 2, h, 0x22000000);
        r.pushClip(x, y, w, h);

        int first = Math.max(0, (int) (sy / LINE) - 1);
        int last = Math.min(lines.size() - 1, first + visibleLines() + 2);
        float left = textLeft();

        // current line
        float caretRowY = y + PAD + line * LINE - sy;
        if (!hasSelection()) r.rect(x + gutter + 2, caretRowY, w - gutter - 2, LINE, 0, Color.multiplyAlpha(0x0CFFFFFF, 0.5f + 0.5f * focus));

        // error lines
        tipText = null;
        boolean hover = context.hoverAllowed && contains(context.mouseX, context.mouseY);
        int hoverLine = hover ? lineAt(context.mouseY) : -1;
        for (ScriptDiagnostic d : diagnostics) {
            int l = d.line() - 1;
            if (l < first || l > last || l >= lines.size()) continue;
            boolean error = !"warning".equalsIgnoreCase(d.severity()) && !"info".equalsIgnoreCase(d.severity());
            int color = error ? Theme.ERROR : 0xFFE5C07B;
            float ly = y + PAD + l * LINE - sy;
            r.rect(x + gutter + 2, ly, w - gutter - 2, LINE, 0, Color.multiplyAlpha(color, 0.07f));
            String text = lines.get(l);
            int from = Math.clamp(d.column() - 1, 0, text.length());
            int to = text.length();
            if (from >= to) {
                from = 0;
            }
            float ux = left + from * cell - sx;
            float uw = Math.max(cell * 2, (to - from) * cell);
            float base = ly + LINE - 2;
            for (float px = 0; px < uw; px += 4) {
                r.line(ux + px, base + ((int) (px / 2) % 2 == 0 ? 0 : 1.2f), ux + Math.min(uw, px + 2), base + ((int) (px / 2) % 2 == 0 ? 1.2f : 0), 0.9f, color);
            }
            r.circle(x + 6, ly + LINE / 2, 2.2f, color);
            if (l == hoverLine && context.mouseX < x + w) {
                tipText = (error ? "Error" : "Warning") + " · " + d.line() + ":" + d.column() + "\n" + d.message();
                tipX = context.mouseX;
                tipY = ly + LINE + 2;
            }
        }

        // selection
        float sel = context.animate(selectionAnim, hasSelection() ? 1 : 0, 2.2f);
        if (hasSelection()) {
            int[] s = selection();
            int selColor = Color.withAlpha(context.theme.accent, 0.3f * Math.max(sel, 0.35f));
            String word = s[0] == s[2] ? lines.get(s[0]).substring(s[1], s[3]) : "";
            if (word.length() > 1 && word.chars().allMatch(Character::isJavaIdentifierPart)) {
                int faint = Color.withAlpha(context.theme.accent, 0.14f);
                for (int l = first; l <= last; l++) {
                    String text = lines.get(l);
                    for (int i = text.indexOf(word); i >= 0; i = text.indexOf(word, i + 1)) {
                        boolean edge = (i == 0 || !Character.isJavaIdentifierPart(text.charAt(i - 1)))
                            && (i + word.length() >= text.length() || !Character.isJavaIdentifierPart(text.charAt(i + word.length())));
                        if (!edge || l == s[0] && i == s[1]) continue;
                        r.rect(left + i * cell - sx, y + PAD + l * LINE - sy, word.length() * cell, LINE, 2.5f, faint);
                    }
                }
            }
            for (int l = Math.max(first, s[0]); l <= Math.min(last, s[2]); l++) {
                int a = l == s[0] ? s[1] : 0;
                int b = l == s[2] ? s[3] : lines.get(l).length() + 1;
                if (b <= a) b = a + 1;
                float ly = y + PAD + l * LINE - sy;
                // corners round only where the selection ends, so the lines merge into one block
                int prevA = l - 1 >= s[0] ? (l - 1 == s[0] ? s[1] : 0) : -1;
                int nextB = l + 1 <= s[2] ? (l + 1 == s[2] ? s[3] : lines.get(l + 1).length() + 1) : -1;
                float rr = 3;
                float tl = l == s[0] || prevA > a ? rr : 0;
                float tr = l == s[0] ? rr : 0;
                float br = l == s[2] || nextB < b ? rr : 0;
                float bl = l == s[2] ? rr : 0;
                r.rect(left + a * cell - sx, ly, (b - a) * cell, LINE, tl, tr, br, bl, selColor);
            }
        }

        // bracket match
        int[] match = matchBracket();
        if (match != null) {
            for (int k = 0; k < 2; k++) {
                int ml = match[k * 2];
                int mc = match[k * 2 + 1];
                if (ml < first || ml > last) continue;
                float bx = left + mc * cell - sx;
                float by = y + PAD + ml * LINE - sy;
                r.rect(bx, by + 1, cell, LINE - 2, 2, Color.multiplyAlpha(0x1FFFFFFF, focus));
                r.outline(bx, by + 1, cell, LINE - 2, 2, 0.8f, context.theme.accent(0.6f * focus));
            }
        }

        // text + gutter
        for (int l = first; l <= last; l++) {
            float ly = y + PAD + l * LINE - sy;
            float ty = Theme.textY(FONT, SIZE, ly + LINE / 2);
            String number = String.valueOf(l + 1);
            r.text(FONT, number, x + gutter - 4 - FONT.width(number, SIZE), ty, SIZE, l == line ? Theme.TEXT_80 : Theme.MUTED);
            String text = lines.get(l);
            float textX = left - sx;
            int startCol = Math.max(0, (int) (sx / cell) - 1);
            int endCol = Math.min(text.length(), startCol + (int) ((w - gutter) / cell) + 2);
            scan(text, states[l], (from, to, color) -> {
                for (int c = Math.max(from, startCol); c < Math.min(to, endCol); c++) {
                    char ch = text.charAt(c);
                    if (ch == ' ') continue;
                    String g = String.valueOf(ch);
                    r.text(FONT, g, textX + c * cell + (cell - FONT.width(g, SIZE)) / 2, ty, SIZE, color);
                }
            });
        }
        r.rect(x + gutter + 2, y, 1, h, 0x0FFFFFFF);

        // caret
        float targetX = left + col * cell - sx;
        float targetY = y + PAD + line * LINE - sy;
        float cx = context.animate(caretX, targetX, 3.2f);
        float cy = context.animate(caretY, targetY, 3.2f);
        if (Math.abs(cx - targetX) > 200) caretX.set(cx = targetX);
        if (Math.abs(cy - targetY) > 200) caretY.set(cy = targetY);
        if (focused) {
            long since = System.currentTimeMillis() - caretMovedAt;
            float blink = since < 500 ? 1 : 0.5f + 0.5f * (float) Math.cos((since - 500) / 1000.0 * Math.PI * 2);
            r.rect(cx - 0.5f, cy + 1, 1.4f, LINE - 2, 0.7f, context.theme.accent(Math.clamp(blink, 0.1f, 1) * focus));
        }

        // scrollbar
        if (contentHeight() > h) {
            float track = h - 8;
            float thumb = Math.max(24, track * Math.min(1, h / contentHeight()));
            float max = Math.max(1, contentHeight() - h + LINE * 3);
            float at = track > thumb ? (track - thumb) * Math.clamp(sy / max, 0, 1) : 0;
            boolean overBar = hover && context.mouseX > x + w - 9;
            r.rect(x + w - 6, y + 4 + at, 3, thumb, 1.5f, overBar || draggingBar ? 0x40FFFFFF : 0x1FFFFFFF);
        }
        r.popClip();

        renderCompletions(context, r, cx, cy, sx);

        // error tooltip
        float tip = context.animate(tipAnim, tipText != null ? 1 : 0, 1.8f);
        if (tipText != null) lastTip = tipText;
        if (tip > 0.01f && lastTip != null) {
            String[] parts = lastTip.split("\n", 2);
            String head = parts[0];
            String body = parts.length > 1 ? parts[1] : "";
            float tw = Math.min(320, Math.max(Theme.MEDIUM.width(head, Theme.DESCRIPTION_SIZE), Theme.REGULAR.width(body, Theme.DESCRIPTION_SIZE)) + 16);
            List<String> wrapped = wrap(body, tw - 16);
            float th = 20 + wrapped.size() * 12;
            float tx = Math.min(tipX, context.screenWidth - tw - 6);
            float tyy = tipY + (1 - tip) * 4;
            if (tyy + th > context.screenHeight - 4) tyy = tipY - LINE - th - 4;
            r.pushAlpha(tip);
            r.shadow(tx, tyy + 3, tw, th, 7, 12, 0x90000000);
            r.rect(tx, tyy, tw, th, 7, Theme.POPOVER);
            r.rect(tx, tyy + 4, 2, th - 8, 1, Theme.ERROR);
            r.text(Theme.MEDIUM, head, tx + 9, Theme.textY(Theme.MEDIUM, Theme.DESCRIPTION_SIZE, tyy + 10), Theme.DESCRIPTION_SIZE, Theme.ERROR);
            for (int i = 0; i < wrapped.size(); i++) {
                r.text(Theme.REGULAR, wrapped.get(i), tx + 9, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, tyy + 22 + i * 12), Theme.DESCRIPTION_SIZE, Theme.TEXT_80);
            }
            r.popAlpha();
        }
    }

    private @Nullable String lastTip;

    private static List<String> wrap(String text, float width) {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\n")) {
            StringBuilder current = new StringBuilder();
            for (String word : para.split(" ")) {
                String next = current.isEmpty() ? word : current + " " + word;
                if (Theme.REGULAR.width(next, Theme.DESCRIPTION_SIZE) > width && !current.isEmpty()) {
                    out.add(current.toString());
                    current = new StringBuilder(word);
                } else {
                    current = new StringBuilder(next);
                }
            }
            out.add(current.toString());
            if (out.size() > 8) break;
        }
        return out;
    }

    // ---- brackets ----

    private int @Nullable [] matchBracket() {
        String text = lines.get(line);
        int at = -1;
        if (col < text.length() && "(){}[]".indexOf(text.charAt(col)) >= 0) at = col;
        else if (col > 0 && "(){}[]".indexOf(text.charAt(col - 1)) >= 0) at = col - 1;
        if (at < 0) return null;
        char c = text.charAt(at);
        String open = "({[";
        String close = ")}]";
        boolean forward = open.indexOf(c) >= 0;
        char want = forward ? close.charAt(open.indexOf(c)) : open.charAt(close.indexOf(c));
        int depth = 0;
        int l = line;
        int i = at;
        int scanned = 0;
        while (l >= 0 && l < lines.size() && scanned < 20000) {
            String s = lines.get(l);
            while (i >= 0 && i < s.length()) {
                char ch = s.charAt(i);
                if (ch == c) depth++;
                else if (ch == want && --depth == 0) return new int[] { line, at, l, i };
                i += forward ? 1 : -1;
                scanned++;
            }
            l += forward ? 1 : -1;
            if (l < 0 || l >= lines.size()) break;
            i = forward ? 0 : lines.get(l).length() - 1;
        }
        return null;
    }

    // ---- completion ----

    private String wordBefore() {
        String text = lines.get(line);
        int i = col;
        while (i > 0 && Character.isJavaIdentifierPart(text.charAt(i - 1))) i--;
        return text.substring(i, col);
    }

    private void updateCompletions() {
        String prefix = wordBefore();
        if (prefix.isEmpty()) {
            completionOpen = false;
            return;
        }
        List<String> found = new ArrayList<>();
        String lower = prefix.toLowerCase(Locale.ROOT);
        for (String c : COMPLETIONS) if (c.toLowerCase(Locale.ROOT).startsWith(lower) && !c.equals(prefix) && !found.contains(c)) found.add(c);
        if (found.isEmpty()) {
            completionOpen = false;
            return;
        }
        if (!completionOpen) completionAnim.set(0);
        completions = found;
        completionIndex = Math.min(completionIndex, found.size() - 1);
        completionOpen = true;
    }

    private void acceptCompletion() {
        String word = completions.get(completionIndex);
        String prefix = wordBefore();
        snapshot(0);
        anchorLine = -1;
        insert(word.substring(prefix.length()));
        completionOpen = false;
    }

    private void renderCompletions(GuiContext context, Renderer2D r, float cx, float cy, float sx) {
        float open = context.animate(completionAnim, completionOpen && focused ? 1 : 0, 2.4f);
        if (open < 0.01f || completions.isEmpty()) return;
        int shown = Math.min(7, completions.size());
        float rowH = 15;
        float pw = 0;
        for (String c : completions) pw = Math.max(pw, FONT.width(c, SIZE));
        pw += 32;
        float px = Math.min(cx - wordBefore().length() * cell - 6, x + w - pw - 4);
        float py = cy + LINE + 2;
        float ph = shown * rowH + 6;
        if (py + ph > y + h) py = cy - ph - 2;
        float eased = Animation.easeOutBack(open);
        r.pushAlpha(Math.min(1, open * 1.5f));
        r.push();
        r.translate(px, py);
        r.scale(1, 0.8f + 0.2f * eased);
        r.translate(-px, -py);
        r.shadow(px, py + 3, pw, ph, 6, 12, 0x90000000);
        r.rect(px, py, pw, ph, 6, Theme.POPOVER);
        r.outline(px, py, pw, ph, 6, 1, Theme.CARD_BORDER);
        int start = Math.max(0, Math.min(completionIndex - shown + 1, completions.size() - shown));
        for (int i = 0; i < shown; i++) {
            int k = start + i;
            float ry = py + 3 + i * rowH;
            String c = completions.get(k);
            if (k == completionIndex) r.rect(px + 3, ry, pw - 6, rowH, 4, context.theme.accent(0.25f));
            Kind kind = kindOf(c);
            float ix = px + 4;
            float iy = ry + 2;
            float is = rowH - 4;
            r.rect(ix, iy, is, is, 3, Color.multiplyAlpha(kind.color, 0.2f));
            r.icon(kind.icon, ix + is / 2, iy + is / 2, is * 0.72f, kind.color);
            r.text(FONT, c, px + 20, Theme.textY(FONT, SIZE, ry + rowH / 2), SIZE, k == completionIndex ? Theme.TEXT : Theme.TEXT_80);
        }
        r.pop();
        r.popAlpha();
    }

    // ---- input ----

    boolean mouseClicked(float mx, float my, int button, boolean shift) {
        if (!contains(mx, my)) {
            focus(false);
            return false;
        }
        focused = true;
        completionOpen = false;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return true;
        if (mx > x + w - 9 && contentHeight() > h) {
            float track = h - 8;
            float thumb = Math.max(24, track * Math.min(1, h / contentHeight()));
            float max = Math.max(1, contentHeight() - h + LINE * 3);
            float at = track > thumb ? (track - thumb) * Math.clamp(smoothY.get() / max, 0, 1) : 0;
            barGrab = my - (y + 4 + at);
            if (barGrab < 0 || barGrab > thumb) barGrab = thumb / 2;
            draggingBar = true;
            return true;
        }
        int l = lineAt(my);
        int c = colAt(l, mx);
        long now = System.currentTimeMillis();
        clickCount = now - lastClickAt < 400 && l == line ? clickCount + 1 : 1;
        lastClickAt = now;
        if (clickCount == 2) {
            String text = lines.get(l);
            int a = c;
            int b = c;
            while (a > 0 && Character.isJavaIdentifierPart(text.charAt(a - 1))) a--;
            while (b < text.length() && Character.isJavaIdentifierPart(text.charAt(b))) b++;
            anchorLine = l;
            anchorCol = a;
            line = l;
            col = b;
            caretMovedAt = now;
            return true;
        }
        if (clickCount >= 3) {
            anchorLine = l;
            anchorCol = 0;
            line = l;
            col = lines.get(l).length();
            caretMovedAt = now;
            return true;
        }
        if (shift) {
            if (anchorLine < 0) {
                anchorLine = line;
                anchorCol = col;
            }
        } else {
            anchorLine = l;
            anchorCol = c;
        }
        line = l;
        col = c;
        preferredCol = -1;
        caretMovedAt = now;
        dragging = true;
        return true;
    }

    void mouseReleased() {
        dragging = false;
        draggingBar = false;
    }

    boolean mouseScrolled(float mx, float my, double amount, boolean shift) {
        if (!contains(mx, my)) return false;
        if (shift) scrollX -= (float) amount * cell * 6;
        else scrollY -= (float) amount * LINE * 3;
        clampScroll();
        return true;
    }

    private void beginShift(boolean shift) {
        if (shift) {
            if (anchorLine < 0) {
                anchorLine = line;
                anchorCol = col;
            }
        } else {
            anchorLine = -1;
        }
    }

    private void moveWord(int dir) {
        String text = lines.get(line);
        if (dir < 0) {
            if (col == 0) {
                if (line > 0) col = lines.get(--line).length();
                return;
            }
            int i = col;
            while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) i--;
            boolean word = i > 0 && Character.isJavaIdentifierPart(text.charAt(i - 1));
            while (i > 0 && !Character.isWhitespace(text.charAt(i - 1)) && Character.isJavaIdentifierPart(text.charAt(i - 1)) == word) i--;
            col = i;
        } else {
            if (col == text.length()) {
                if (line < lines.size() - 1) {
                    line++;
                    col = 0;
                }
                return;
            }
            int i = col;
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) i++;
            boolean word = i < text.length() && Character.isJavaIdentifierPart(text.charAt(i));
            while (i < text.length() && !Character.isWhitespace(text.charAt(i)) && Character.isJavaIdentifierPart(text.charAt(i)) == word) i++;
            col = i;
        }
    }

    private static String leading(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == ' ') i++;
        return s.substring(0, i);
    }

    /** Returns true when the key was used; {@code onSave} runs on Ctrl+S. */
    boolean keyPressed(int key, boolean control, boolean shift, Runnable onSave) {
        if (!focused) return false;
        if (completionOpen) {
            switch (key) {
                case InputConstants.KEY_DOWN -> {
                    completionIndex = (completionIndex + 1) % completions.size();
                    return true;
                }
                case InputConstants.KEY_UP -> {
                    completionIndex = (completionIndex - 1 + completions.size()) % completions.size();
                    return true;
                }
                case InputConstants.KEY_TAB, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    acceptCompletion();
                    return true;
                }
                case InputConstants.KEY_ESCAPE -> {
                    completionOpen = false;
                    return true;
                }
                default -> {
                }
            }
        }
        if (control) {
            switch (key) {
                case InputConstants.KEY_S -> onSave.run();
                case InputConstants.KEY_A -> {
                    anchorLine = 0;
                    anchorCol = 0;
                    line = lines.size() - 1;
                    col = lines.get(line).length();
                    caretMovedAt = System.currentTimeMillis();
                }
                case InputConstants.KEY_C -> {
                    if (hasSelection()) Minecraft.getInstance().keyboardHandler.setClipboard(selectedText());
                }
                case InputConstants.KEY_X -> {
                    if (hasSelection()) {
                        Minecraft.getInstance().keyboardHandler.setClipboard(selectedText());
                        snapshot(0);
                        deleteSelection();
                        rehighlight();
                        moved();
                    }
                }
                case InputConstants.KEY_V -> {
                    String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                    if (!clip.isEmpty()) {
                        snapshot(0);
                        insert(clip);
                    }
                }
                case InputConstants.KEY_Z -> {
                    if (shift) redo();
                    else undo();
                }
                case InputConstants.KEY_Y -> redo();
                case InputConstants.KEY_D -> {
                    snapshot(0);
                    lines.add(line + 1, lines.get(line));
                    line++;
                    rehighlight();
                    moved();
                }
                case InputConstants.KEY_SPACE -> {
                    completionIndex = 0;
                    updateCompletions();
                }
                case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT -> {
                    beginShift(shift);
                    moveWord(key == InputConstants.KEY_LEFT ? -1 : 1);
                    moved();
                }
                case InputConstants.KEY_HOME, InputConstants.KEY_END -> {
                    beginShift(shift);
                    line = key == InputConstants.KEY_HOME ? 0 : lines.size() - 1;
                    col = key == InputConstants.KEY_HOME ? 0 : lines.get(line).length();
                    moved();
                }
                case InputConstants.KEY_BACKSPACE -> {
                    snapshot(0);
                    if (!hasSelection()) {
                        anchorLine = line;
                        anchorCol = col;
                        moveWord(-1);
                    }
                    deleteSelection();
                    rehighlight();
                    moved();
                }
                case InputConstants.KEY_DELETE -> {
                    snapshot(0);
                    if (!hasSelection()) {
                        anchorLine = line;
                        anchorCol = col;
                        moveWord(1);
                    }
                    deleteSelection();
                    rehighlight();
                    moved();
                }
                default -> {
                    return key != InputConstants.KEY_LCONTROL && key != InputConstants.KEY_RCONTROL;
                }
            }
            return true;
        }
        switch (key) {
            case InputConstants.KEY_ESCAPE -> {
                if (hasSelection()) anchorLine = -1;
                else focus(false);
            }
            case InputConstants.KEY_LEFT -> {
                if (hasSelection() && !shift) {
                    int[] s = selection();
                    line = s[0];
                    col = s[1];
                    anchorLine = -1;
                } else {
                    beginShift(shift);
                    if (col > 0) col--;
                    else if (line > 0) col = lines.get(--line).length();
                }
                moved();
                completionOpen = false;
            }
            case InputConstants.KEY_RIGHT -> {
                if (hasSelection() && !shift) {
                    int[] s = selection();
                    line = s[2];
                    col = s[3];
                    anchorLine = -1;
                } else {
                    beginShift(shift);
                    if (col < lines.get(line).length()) col++;
                    else if (line < lines.size() - 1) {
                        line++;
                        col = 0;
                    }
                }
                moved();
                completionOpen = false;
            }
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_PAGEUP, InputConstants.KEY_PAGEDOWN -> {
                beginShift(shift);
                int want = preferredCol >= 0 ? preferredCol : col;
                int step = key == InputConstants.KEY_UP ? -1 : key == InputConstants.KEY_DOWN ? 1 : key == InputConstants.KEY_PAGEUP ? -visibleLines() : visibleLines();
                line = Math.clamp(line + step, 0, lines.size() - 1);
                col = Math.min(want, lines.get(line).length());
                ensureVisible();
                caretMovedAt = System.currentTimeMillis();
                preferredCol = want;
            }
            case InputConstants.KEY_HOME -> {
                beginShift(shift);
                int indent = leading(lines.get(line)).length();
                col = col == indent ? 0 : indent;
                moved();
            }
            case InputConstants.KEY_END -> {
                beginShift(shift);
                col = lines.get(line).length();
                moved();
            }
            case InputConstants.KEY_BACKSPACE -> {
                snapshot(1);
                if (hasSelection()) deleteSelection();
                else if (col > 0) {
                    String text = lines.get(line);
                    int remove = 1;
                    if (text.substring(0, col).isBlank()) remove = Math.max(1, ((col - 1) % INDENT.length()) + 1);
                    else if (col < text.length() && pairOf(text.charAt(col - 1)) == text.charAt(col)) {
                        lines.set(line, text.substring(0, col - 1) + text.substring(col + 1));
                        col--;
                        remove = 0;
                    }
                    if (remove > 0) {
                        lines.set(line, text.substring(0, col - remove) + text.substring(col));
                        col -= remove;
                    }
                } else if (line > 0) {
                    String text = lines.remove(line);
                    line--;
                    col = lines.get(line).length();
                    lines.set(line, lines.get(line) + text);
                }
                rehighlight();
                moved();
                if (completionOpen) updateCompletions();
            }
            case InputConstants.KEY_DELETE -> {
                snapshot(2);
                if (hasSelection()) deleteSelection();
                else {
                    String text = lines.get(line);
                    if (col < text.length()) lines.set(line, text.substring(0, col) + text.substring(col + 1));
                    else if (line < lines.size() - 1) lines.set(line, text + lines.remove(line + 1));
                }
                rehighlight();
                moved();
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                snapshot(0);
                deleteSelection();
                String text = lines.get(line);
                String indent = leading(text);
                String before = text.substring(0, col).stripTrailing();
                String after = text.substring(col);
                boolean opens = before.endsWith("{") || before.endsWith("(") || before.endsWith("[") || before.endsWith("->");
                if (opens && !after.isEmpty() && "}])".indexOf(after.strip().isEmpty() ? ' ' : after.strip().charAt(0)) >= 0) {
                    insert("\n" + indent + INDENT + "\n" + indent);
                    line--;
                    col = indent.length() + INDENT.length();
                    moved();
                } else {
                    insert("\n" + indent + (opens ? INDENT : ""));
                    String rest = lines.get(line).substring(col);
                    if (!rest.isEmpty() && rest.charAt(0) == ' ') {
                        lines.set(line, lines.get(line).substring(0, col) + rest.stripLeading());
                        rehighlight();
                    }
                }
            }
            case InputConstants.KEY_TAB -> {
                snapshot(0);
                if (hasSelection() || shift) {
                    int[] s = hasSelection() ? selection() : new int[] { line, col, line, col };
                    for (int l = s[0]; l <= s[2]; l++) {
                        String text = lines.get(l);
                        if (shift) {
                            int remove = Math.min(INDENT.length(), leading(text).length());
                            lines.set(l, text.substring(remove));
                            if (l == line) col = Math.max(0, col - remove);
                            if (l == anchorLine) anchorCol = Math.max(0, anchorCol - remove);
                        } else {
                            lines.set(l, INDENT + text);
                            if (l == line) col += INDENT.length();
                            if (l == anchorLine) anchorCol += INDENT.length();
                        }
                    }
                    rehighlight();
                    moved();
                } else {
                    insert(INDENT.substring(col % INDENT.length()));
                }
            }
            default -> {
                return key != InputConstants.KEY_LSHIFT && key != InputConstants.KEY_RSHIFT;
            }
        }
        return true;
    }

    private static char pairOf(char c) {
        return switch (c) {
            case '(' -> ')';
            case '[' -> ']';
            case '{' -> '}';
            case '"' -> '"';
            case '\'' -> '\'';
            default -> 0;
        };
    }

    void charTyped(int codepoint) {
        if (!focused) return;
        String s = new String(Character.toChars(codepoint));
        char c = s.charAt(0);
        String text = lines.get(line);
        char next = col < text.length() ? text.charAt(col) : 0;
        snapshot(Character.isJavaIdentifierPart(c) ? 3 : 0);
        if (!hasSelection() && (c == ')' || c == ']' || c == '}' || c == '"' || c == '\'') && next == c) {
            col++;
            moved();
            completionOpen = false;
            return;
        }
        if (c == '}' && !hasSelection() && text.substring(0, col).isBlank() && col >= INDENT.length()) {
            lines.set(line, text.substring(INDENT.length()));
            col -= INDENT.length();
        }
        char pair = pairOf(c);
        boolean wrap = pair != 0 && hasSelection();
        if (wrap) {
            String selected = selectedText();
            insert(s + selected + pair);
        } else if (pair != 0 && (next == 0 || " )]};,".indexOf(next) >= 0) && (c != '\'' && c != '"' || col == 0 || !Character.isLetterOrDigit(text.charAt(col - 1)))) {
            insert(s + pair);
            col--;
            moved();
        } else {
            insert(s);
        }
        if (Character.isJavaIdentifierPart(c)) updateCompletions();
        else completionOpen = false;
    }
}
