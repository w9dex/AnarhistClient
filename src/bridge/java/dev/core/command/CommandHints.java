package dev.core.command;

import com.mojang.blaze3d.platform.InputConstants;
import dev.boot.Ruhtles;
import dev.core.event.game.KeyAction;
import dev.core.event.game.KeyEvent;
import dev.core.event.render.RenderOverlayEvent;
import dev.ui.kit.Animation;
import dev.ui.kit.Theme;
import dev.mixin.gui.ChatScreenAccessor;
import dev.mixin.gui.EditBoxAccessor;
import dev.core.module.setting.KeybindSetting;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import dev.core.module.Module;
import dev.features.visuals.screen.ClickGui;
import dev.core.event.bus.EventHandler;
import dev.lib.Color;
import dev.gfx.canvas.Renderer2D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class CommandHints {
    private static final int MAX_ROWS = 8;
    private static final float TEXT = 7.5f;
    private static final float ROW = 12;
    private static final float PAD = 5;

    private record Hint(String text, String note) {
    }

    private static final List<Hint> BIND_ACTIONS = List.of(
        new Hint("add", "Bind a key"),
        new Hint("remove", "Unbind a module"),
        new Hint("list", "Show every bind"),
        new Hint("clear", "Unbind everything but the ClickGUI")
    );

    private final Animation shown = new Animation(0);
    private final Animation highlight = new Animation(0);
    private List<Hint> hints = List.of();
    private String token = "";
    private int selected;
    private int scroll;
    private String lastText = "";
    private @Nullable List<String> keyNames;
    private long lastFrame;
    private @Nullable EditBox highlighted;

    public CommandHints() {
        Ruhtles.EVENT_BUS.subscribe(this);
    }

    private static @Nullable EditBox input() {
        return Minecraft.getInstance().gui.screen() instanceof ChatScreen chat ? ((ChatScreenAccessor) chat).ruhtles$getInput() : null;
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (event.action == KeyAction.Release || hints.isEmpty() || shown.get() < 0.5f) return;
        EditBox input = input();
        if (input == null) return;

        switch (event.key) {
            case InputConstants.KEY_TAB -> {
                complete(input, hints.get(selected));
                event.setCancelled(true);
            }
            case InputConstants.KEY_UP -> {
                selected = (selected - 1 + hints.size()) % hints.size();
                event.setCancelled(true);
            }
            case InputConstants.KEY_DOWN -> {
                selected = (selected + 1) % hints.size();
                event.setCancelled(true);
            }
            default -> {
            }
        }
    }

    private void complete(EditBox input, Hint hint) {
        String text = input.getValue();
        int start = text.lastIndexOf(' ') + 1;
        String before = start == 0 ? CommandManager.PREFIX : text.substring(0, start);
        input.setValue(before + hint.text() + " ");
        input.moveCursorToEnd(false);
    }

    @EventHandler
    private void onRender(RenderOverlayEvent event) {
        EditBox input = input();
        String text = input != null ? input.getValue() : "";
        boolean active = input != null && text.startsWith(CommandManager.PREFIX) && !text.startsWith(CommandManager.PREFIX + CommandManager.PREFIX);

        if (active && !text.equals(lastText)) {
            lastText = text;
            update(text);
        } else if (!active) {
            lastText = "";
        }

        Renderer2D r = event.renderer;
        long now = System.nanoTime();
        float delta = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1.0e9f, 0.1f);
        lastFrame = now;
        if (input != null && input != highlighted) {
            highlighted = input;
            ((EditBoxAccessor) input).ruhtles$getFormatters().addFirst(this::highlight);
        }
        float visible = shown.update(active ? 1 : 0, delta, 16);
        if (visible <= 0.01f || input == null) return;

        int accent = dev.ui.kit.Theme.accentNow();
        float x = input.getX() - 2;
        float bottom = input.getY() - 4;
        float lift = (1 - Animation.easeOutCubic(visible)) * 6;

        r.pushAlpha(visible);
        float listTop = drawList(r, x, bottom + lift, accent, delta);
        drawSyntax(r, text, x, listTop - 3 + lift, accent);
        r.popAlpha();
    }

    private float drawList(Renderer2D r, float x, float bottom, int accent, float delta) {
        if (hints.isEmpty()) return bottom;

        int rows = Math.min(MAX_ROWS, hints.size());
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + rows) scroll = selected - rows + 1;

        float textWidth = 0;
        float noteWidth = 0;
        for (int i = scroll; i < scroll + rows; i++) {
            textWidth = Math.max(textWidth, Theme.MEDIUM.width(hints.get(i).text(), TEXT));
            noteWidth = Math.max(noteWidth, Theme.REGULAR.width(hints.get(i).note(), TEXT - 1));
        }
        float width = PAD * 2 + textWidth + 12 + noteWidth;
        float height = rows * ROW + PAD;
        float top = bottom - height;

        r.shadow(x, top + 2, width, height, 5, 8, 0x88000000);
        r.rect(x, top, width, height, 5, 0xF00C0C0E);
        r.outline(x, top, width, height, 5, 1, 0x1FFFFFFF);

        float highlightY = highlight.update(selected - scroll, delta, 22);
        r.rect(x + 2, top + PAD / 2 + highlightY * ROW, width - 4, ROW, 3.5f, Color.withAlpha(accent, 0.16f));

        for (int i = 0; i < rows; i++) {
            Hint hint = hints.get(scroll + i);
            float centerY = top + PAD / 2 + i * ROW + ROW / 2;
            boolean picked = scroll + i == selected;

            int typed = Math.min(token.length(), hint.text().length());
            String head = hint.text().substring(0, typed);
            String tail = hint.text().substring(typed);
            float textY = Theme.textY(Theme.MEDIUM, TEXT, centerY);
            r.text(Theme.MEDIUM, head, x + PAD, textY, TEXT, accent);
            r.text(Theme.MEDIUM, tail, x + PAD + Theme.MEDIUM.width(head, TEXT), textY, TEXT, picked ? Theme.TEXT : 0xCCFFFFFF);
            r.text(Theme.REGULAR, hint.note(), x + width - PAD - Theme.REGULAR.width(hint.note(), TEXT - 1),
                Theme.textY(Theme.REGULAR, TEXT - 1, centerY), TEXT - 1, picked ? 0xB3FFFFFF : 0x73FFFFFF);
        }

        if (scroll > 0) r.rect(x + width / 2 - 6, top + 1.5f, 12, 1, 0.5f, 0x55FFFFFF);
        if (scroll + rows < hints.size()) r.rect(x + width / 2 - 6, bottom - 2.5f, 12, 1, 0.5f, 0x55FFFFFF);
        return top;
    }

    private void drawSyntax(Renderer2D r, String text, float x, float bottom, int accent) {
        if (!text.startsWith(CommandManager.PREFIX)) return;
        String[] words = text.substring(CommandManager.PREFIX.length()).split(" ", -1);
        String syntax = syntax(words);
        if (syntax == null) return;

        String[] parts = syntax.split(" ");
        int current = words.length - 1;
        float width = PAD * 2 - 4;
        for (String part : parts) width += Theme.MEDIUM.width(part, TEXT) + 4;
        float height = ROW + 2;
        float top = bottom - height;
        r.rect(x, top, width, height, 5, 0xE60C0C0E);
        r.outline(x, top, width, height, 5, 1, 0x14FFFFFF);

        float cursor = x + PAD;
        float textY = Theme.textY(Theme.MEDIUM, TEXT, top + height / 2);
        for (int i = 0; i < parts.length; i++) {
            boolean argument = parts[i].startsWith("<");
            int color = i == current ? accent : argument ? 0x8CFFFFFF : 0xD9FFFFFF;
            r.text(Theme.MEDIUM, parts[i], cursor, textY, TEXT, color);
            float partWidth = Theme.MEDIUM.width(parts[i], TEXT);
            if (i == current) r.rect(cursor, top + height - 3, partWidth, 1, 0.5f, Color.withAlpha(accent, 0.8f));
            cursor += partWidth + 4;
        }
    }

    private @Nullable FormattedCharSequence highlight(String visible, int offset) {
        EditBox input = highlighted;
        if (input == null) return null;
        String text = input.getValue();
        if (!text.startsWith(CommandManager.PREFIX) || text.length() <= CommandManager.PREFIX.length()
            || !Character.isLetter(text.codePointAt(CommandManager.PREFIX.length()))) return null;

        int accent = dev.ui.kit.Theme.accentNow() & 0xFFFFFF;
        int[] colors = new int[text.length()];
        boolean[] wrong = new boolean[text.length()];
        java.util.Arrays.fill(colors, 0xFFFFFF);

        String[] words = text.substring(CommandManager.PREFIX.length()).split(" ", -1);
        int position = CommandManager.PREFIX.length();
        colors[0] = accent;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            int kind = kind(words, i);
            for (int c = position; c < position + word.length(); c++) {
                colors[c] = switch (kind) {
                    case 0 -> accent;
                    case 1 -> 0x9AD7FF;
                    case 2 -> 0xFFFFFF;
                    case 3 -> 0xFFD37A;
                    default -> 0xFF6B6B;
                };
                wrong[c] = kind < 0 && i < words.length - 1;
                if (kind < 0 && i == words.length - 1) colors[c] = 0xB0B0B8;
            }
            position += word.length() + 1;
        }

        List<FormattedCharSequence> parts = new ArrayList<>();
        int end = Math.min(text.length(), offset + visible.length());
        int start = offset;
        while (start < end) {
            int stop = start + 1;
            while (stop < end && colors[stop] == colors[start] && wrong[stop] == wrong[start]) stop++;
            Style style = Style.EMPTY.withColor(colors[start]).withUnderlined(wrong[start]);
            parts.add(FormattedCharSequence.forward(text.substring(start, stop), style));
            start = stop;
        }
        return FormattedCharSequence.composite(parts);
    }

    private static int kind(String[] words, int index) {
        String word = words[index].toLowerCase(Locale.ROOT);
        if (index == 0) {
            return Ruhtles.COMMANDS.get(word) != null ? 0 : -1;
        }
        String command = words[0].toLowerCase(Locale.ROOT);
        if (!command.equals("bind") && !command.equals("b")) return -1;
        String action = words[1].toLowerCase(Locale.ROOT);
        boolean add = action.equals("add") || action.equals("set");
        boolean remove = action.equals("remove") || action.equals("del") || action.equals("delete") || action.equals("unbind");
        if (index == 1) {
            if (add || remove || action.equals("list") || action.equals("clear")) return 1;
            return module(word) != null ? 2 : -1;
        }
        if (index == 2 && (add || remove)) return module(word) != null ? 2 : -1;
        if ((index == 3 && add) || (index == 2 && module(action) != null)) {
            return CommandManager.parseKey(word) != KeybindSetting.NONE ? 3 : -1;
        }
        return -1;
    }

    private static @Nullable String syntax(String[] words) {
        String command = words[0].toLowerCase(Locale.ROOT);
        if (!command.equals("bind") && !command.equals("b")) {
            Command c = Ruhtles.COMMANDS.get(command);
            return c == null ? null : c.syntax;
        }
        if (words.length < 2) return ".bind <add|remove|list|clear>";
        return switch (words[1].toLowerCase(Locale.ROOT)) {
            case "add", "set" -> ".bind add <module> <key>";
            case "remove", "del", "delete", "unbind" -> ".bind remove <module>";
            case "list" -> ".bind list";
            case "clear" -> ".bind clear";
            default -> words.length > 1 && !words[1].isEmpty() && module(words[1]) != null ? ".bind <module> <key>" : ".bind <add|remove|list|clear>";
        };
    }

    private void update(String text) {
        String[] words = text.substring(CommandManager.PREFIX.length()).split(" ", -1);
        token = words[words.length - 1];
        List<Hint> all = candidates(words);
        String wanted = normalize(token);
        List<Hint> matching = new ArrayList<>();
        for (Hint hint : all) {
            if (normalize(hint.text()).startsWith(wanted)) matching.add(hint);
        }
        if (matching.size() == 1 && matching.getFirst().text().equalsIgnoreCase(token)) matching.clear();
        hints = matching;
        selected = 0;
        scroll = 0;
        highlight.set(0);
    }

    private List<Hint> candidates(String[] words) {
        int index = words.length - 1;
        if (index == 0) {
            List<Hint> commands = new ArrayList<>();
            for (Command c : Ruhtles.COMMANDS.getAll()) if (!c.hidden()) commands.add(new Hint(c.name, c.description));
            return commands;
        }

        String command = words[0].toLowerCase(Locale.ROOT);
        if (!command.equals("bind") && !command.equals("b")) return List.of();

        String action = words[1].toLowerCase(Locale.ROOT);
        if (index == 1) {
            List<Hint> list = new ArrayList<>(BIND_ACTIONS);
            list.addAll(modules());
            return list;
        }
        boolean add = action.equals("add") || action.equals("set");
        boolean remove = action.equals("remove") || action.equals("del") || action.equals("delete") || action.equals("unbind");
        if (index == 2 && (add || remove)) return modules();
        if ((index == 3 && add) || (index == 2 && !add && !remove && module(words[1]) != null)) return keys();
        return List.of();
    }

    private static List<Hint> modules() {
        List<Hint> list = new ArrayList<>();
        for (Module module : Ruhtles.MODULES.getAll()) {
            String note = module.bind.isBound() ? "on " + module.bind.keyName() : module.category.name().charAt(0) + module.category.name().substring(1).toLowerCase(Locale.ROOT);
            list.add(new Hint(module.name, note));
        }
        return list;
    }

    private List<Hint> keys() {
        if (keyNames == null) {
            Set<String> names = new LinkedHashSet<>();
            names.addAll(List.of("rshift", "lshift", "rctrl", "lctrl", "ralt", "lalt", "insert", "delete", "home", "end", "pgup", "pgdn", "grave", "caps", "tab"));
            for (int i = 1; i <= 12; i++) names.add("f" + i);
            for (char c = 'a'; c <= 'z'; c++) names.add(String.valueOf(c));
            for (int i = 0; i <= 9; i++) names.add(String.valueOf(i));
            names.addAll(CommandManager.KEY_ALIASES.keySet());
            keyNames = new ArrayList<>(names);
        }
        List<Hint> list = new ArrayList<>();
        for (String name : keyNames) list.add(new Hint(name, "key"));
        return list;
    }

    private static @Nullable Module module(String name) {
        String wanted = normalize(name);
        for (Module module : Ruhtles.MODULES.getAll()) {
            if (normalize(module.name).equals(wanted)) return module;
            for (String alias : module.aliases()) {
                if (normalize(alias).equals(wanted)) return module;
            }
        }
        return null;
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "");
    }
}
