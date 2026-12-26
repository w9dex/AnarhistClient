package dev.ui.clickgui;

import dev.game.net.proxy.ProxyEntry;
import dev.game.net.proxy.ProxyTester;
import dev.game.net.proxy.Proxies;
import dev.ui.kit.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;

/** Proxy manager drawn with plain vanilla widgets: saved list on the left, editor on the right. */
public class ProxyScreen extends Screen {
    private static final int GREEN = 0xFF5BD178;
    private static final int YELLOW = 0xFFF2C94C;
    private static final int ERROR = 0xFFFF6B6B;
    private static final int LABEL = 0xFFA0A0A0;
    private static final int WIDTH = 460;
    private static final int LEFT = 216;
    private static final int RIGHT_X = 232;
    private static final int RIGHT = WIDTH - RIGHT_X;
    private static final int TOP = 80;
    private static String testTarget = "mc.hypixel.net:25565";

    private final @Nullable Screen parent;
    private @Nullable ProxyEntry editing;
    private ProxyEntry.Type type = ProxyEntry.Type.SOCKS5;
    private final EditBox name = box("Name", 32, c -> c >= 32 && c != 127);
    private final EditBox host = box("Host", 255, c -> c > 32 && c < 127);
    private final EditBox port = box("Port", 5, c -> c >= '0' && c <= '9');
    private final EditBox user = box("Login", 255, c -> c > 32 && c != 127);
    private final EditBox pass = box("Password", 255, c -> c >= 32 && c != 127);
    private final EditBox target = box("host:port", 255, c -> c > 32 && c < 127);
    private @Nullable CycleButton<ProxyEntry.Type> typeButton;
    private @Nullable Button enabledButton;
    private @Nullable Button pingsButton;
    private @Nullable Button deleteButton;
    private @Nullable ProxyList list;
    private String message = "";
    private int messageColor = LABEL;
    private volatile String testResult = "";
    private volatile int testColor = LABEL;

    public ProxyScreen(@Nullable Screen parent) {
        super(Component.literal(Lang.tr("Proxy")));
        this.parent = parent;
        port.setValue("1080");
        ProxyEntry sel = Proxies.selected();
        if (sel != null) edit(sel);
        net.minecraft.client.multiplayer.ServerData current = Minecraft.getInstance().getCurrentServer();
        if (current != null) testTarget = current.ip;
        target.setValue(testTarget);
    }

    public static String buttonLabel() {
        ProxyEntry active = Proxies.active();
        return Lang.tr("Proxy") + ": " + (active == null ? "§7" + Lang.tr("off") : "§a" + active.label());
    }

    private static String tr(String s) {
        return Lang.tr(s);
    }

    private EditBox box(String hint, int max, IntPredicate allowed) {
        EditBox b = new EditBox(font, 0, 0, 100, 20, Component.literal(Lang.tr(hint)));
        b.setMaxLength(max);
        b.setHint(Component.literal(Lang.tr(hint)));
        b.setResponder(s -> {
            StringBuilder sb = new StringBuilder(s.length());
            s.codePoints().filter(allowed).forEach(sb::appendCodePoint);
            String clean = sb.toString();
            if (!clean.equals(s)) b.setValue(clean);
        });
        return b;
    }

    private static void place(EditBox b, int x, int y, int w) {
        b.setX(x);
        b.setY(y);
        b.setWidth(w);
    }

    private void edit(ProxyEntry p) {
        editing = p;
        type = p.type;
        if (typeButton != null) typeButton.setValue(type);
        name.setValue(p.name);
        host.setValue(p.host);
        port.setValue(String.valueOf(p.port));
        user.setValue(p.username);
        pass.setValue(p.password);
    }

    @Override
    protected void init() {
        int x = width / 2 - WIDTH / 2;
        int rx = x + RIGHT_X;

        enabledButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            if (!Proxies.enabled() && Proxies.selected() == null) {
                say(tr("Pick or save a proxy first"), ERROR);
            } else {
                Proxies.setEnabled(!Proxies.enabled());
                message = "";
            }
            updateLabels();
        }).bounds(x, 42, 150, 20).build());
        pingsButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            Proxies.setUsePings(!Proxies.usePings());
            updateLabels();
        }).bounds(x + 154, 42, 170, 20).build());
        addRenderableWidget(Button.builder(Component.literal(tr("Import")), b -> importClipboard())
            .bounds(x + WIDTH - 100, 42, 100, 20).build());

        int listBottom = height - 34;
        list = new ProxyList(minecraft, LEFT, Math.max(40, listBottom - TOP), x, TOP);
        list.refresh();
        addRenderableWidget(list);

        int fy = TOP;
        int typeWidth = 80;
        place(name, rx, fy, RIGHT - typeWidth - 4);
        addRenderableWidget(name);
        typeButton = addRenderableWidget(CycleButton.builder((ProxyEntry.Type t) -> Component.literal(t.name()), type)
            .withValues(ProxyEntry.Type.values())
            .displayOnlyValue()
            .create(rx + RIGHT - typeWidth, fy, typeWidth, 20, Component.literal(tr("Type")), (b, v) -> type = v));
        fy += 24;
        int portWidth = 66;
        place(host, rx, fy, RIGHT - portWidth - 4);
        place(port, rx + RIGHT - portWidth, fy, portWidth);
        addRenderableWidget(host);
        addRenderableWidget(port);
        fy += 24;
        int half = (RIGHT - 4) / 2;
        place(user, rx, fy, half);
        place(pass, rx + half + 4, fy, RIGHT - half - 4);
        addRenderableWidget(user);
        addRenderableWidget(pass);
        fy += 24;
        addRenderableWidget(Button.builder(Component.literal(tr("Save")), b -> save()).bounds(rx, fy, half, 20).build());
        addRenderableWidget(Button.builder(Component.literal(tr("New")), b -> {
            editing = null;
            type = ProxyEntry.Type.SOCKS5;
            if (typeButton != null) typeButton.setValue(type);
            name.setValue("");
            host.setValue("");
            port.setValue("1080");
            user.setValue("");
            pass.setValue("");
            setFocused(name);
        }).bounds(rx + half + 4, fy, RIGHT - half - 4, 20).build());
        fy += 24 + 14;
        int testWidth = 66;
        place(target, rx, fy, RIGHT - testWidth - 4);
        addRenderableWidget(target);
        addRenderableWidget(Button.builder(Component.literal(tr("Test")), b -> test())
            .bounds(rx + RIGHT - testWidth, fy, testWidth, 20).build());

        int by = height - 28;
        deleteButton = addRenderableWidget(Button.builder(Component.literal(tr("Delete")), b -> {
            ProxyEntry e = list.getSelected() == null ? null : list.getSelected().proxy;
            if (e == null) return;
            Proxies.remove(e);
            if (editing == e) editing = null;
            say(Lang.format("Removed %s", e.label()), LABEL);
            list.refresh();
        }).bounds(width / 2 - 154, by, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal(tr("Back")), b -> onClose())
            .bounds(width / 2 + 4, by, 150, 20).build());
        updateLabels();
    }

    private void updateLabels() {
        if (enabledButton != null) enabledButton.setMessage(Component.literal(tr("Proxy") + ": " + (Proxies.enabled() ? "§a" + tr("on") : "§7" + tr("off"))));
        if (pingsButton != null) pingsButton.setMessage(Component.literal(tr("Use for pings") + ": " + (Proxies.usePings() ? "§a" + tr("on") : "§7" + tr("off"))));
        if (deleteButton != null) deleteButton.active = list != null && list.getSelected() != null;
    }

    @Override
    public void tick() {
        updateLabels();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == 257 || event.key() == 335) {
            if (target.isFocused()) {
                test();
                return true;
            }
            if (name.isFocused() || host.isFocused() || port.isFocused() || user.isFocused() || pass.isFocused()) {
                save();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int x = width / 2 - WIDTH / 2;
        int rx = x + RIGHT_X;
        g.centeredText(font, tr("Proxy manager"), width / 2, 12, 0xFFFFFFFF);
        ProxyEntry active = Proxies.active();
        String state = active == null ? tr("Direct connection") : tr("Through") + " " + active.label() + " (" + active.type + ")";
        g.centeredText(font, fit(message.isEmpty() ? state : message, WIDTH),
            width / 2, 26, message.isEmpty() ? (active == null ? LABEL : GREEN) : messageColor);
        g.text(font, tr("Saved proxies"), x, TOP - 11, LABEL);
        g.text(font, fit(editing == null ? tr("New proxy") : tr("Editing") + " " + editing.label(), RIGHT), rx, TOP - 11, LABEL);
        g.text(font, tr("Test through the proxy to"), rx, TOP + 24 * 4 + 3, LABEL);
        String result = testResult;
        if (!result.isEmpty()) g.text(font, fit(result, RIGHT), rx, TOP + 24 * 5 + 18, testColor);
        if (list != null && list.children().isEmpty()) {
            g.centeredText(font, fit(tr("No proxies yet: fill the fields and press Save"), LEFT - 8), x + LEFT / 2, TOP + 20, 0xFF808080);
        }
    }

    private String fit(String s, int max) {
        if (font.width(s) <= max) return s;
        return font.plainSubstrByWidth(s, max - font.width("...")) + "...";
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private void importClipboard() {
        String text = minecraft.keyboardHandler.getClipboard();
        int added = 0;
        for (String raw : text.split("[\\r\\n,; ]+")) {
            ProxyEntry e = parseLine(raw.trim());
            if (e == null) continue;
            boolean dup = false;
            for (ProxyEntry o : Proxies.all()) {
                if (o.host.equalsIgnoreCase(e.host) && o.port == e.port && o.username.equals(e.username)) dup = true;
            }
            if (dup) continue;
            Proxies.put(null, e);
            added++;
        }
        if (added == 0) say(tr("No new proxies in the clipboard"), ERROR);
        else say(Lang.format("Imported %s proxies", String.valueOf(added)), GREEN);
        if (list != null) list.refresh();
    }

    private @Nullable ProxyEntry parseLine(String line) {
        if (line.isEmpty()) return null;
        ProxyEntry.Type t = type;
        int scheme = line.indexOf("://");
        if (scheme > 0) {
            t = ProxyEntry.parseType(line.substring(0, scheme));
            line = line.substring(scheme + 3);
        }
        String login = "";
        String password = "";
        int at = line.lastIndexOf('@');
        if (at >= 0) {
            String auth = line.substring(0, at);
            line = line.substring(at + 1);
            int c = auth.indexOf(':');
            login = c < 0 ? auth : auth.substring(0, c);
            password = c < 0 ? "" : auth.substring(c + 1);
        }
        String[] parts = line.split(":");
        if (parts.length < 2) return null;
        int port;
        try {
            port = Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException ex) {
            return null;
        }
        if (parts.length >= 4 && login.isEmpty()) {
            login = parts[2];
            password = parts[3];
        }
        ProxyEntry e = new ProxyEntry("", t, parts[0].trim(), port, login, password);
        return e.valid() ? e : null;
    }

    private void say(String text, int color) {
        message = text;
        messageColor = color;
    }

    private @Nullable ProxyEntry fromFields() {
        int p;
        try {
            p = Integer.parseInt(port.getValue().trim());
        } catch (NumberFormatException e) {
            p = 0;
        }
        ProxyEntry e = new ProxyEntry(name.getValue().trim(), type, host.getValue().trim(), p, user.getValue().trim(), pass.getValue());
        return e.valid() ? e : null;
    }

    private void save() {
        ProxyEntry e = fromFields();
        if (e == null) {
            say(tr("Fill the host and a port from 1 to 65535"), ERROR);
            return;
        }
        Proxies.put(editing, e);
        edit(e);
        say(tr("Saved") + " " + e.label(), GREEN);
        if (list != null) list.refresh();
    }

    private void test() {
        ProxyEntry e = fromFields();
        if (e == null) {
            testResult = tr("Fill the host and a port from 1 to 65535");
            testColor = ERROR;
            return;
        }
        testTarget = target.getValue().trim().isEmpty() ? "mc.hypixel.net:25565" : target.getValue().trim();
        testResult = tr("Testing...");
        testColor = YELLOW;
        ProxyTester.test(e, testTarget, res -> minecraft.execute(() -> {
            testResult = res.ok() ? "OK  " + res.message() : res.message();
            testColor = res.ok() ? GREEN : ERROR;
        }));
    }

    private class ProxyList extends ObjectSelectionList<ProxyRow> {
        ProxyList(Minecraft mc, int width, int height, int x, int y) {
            super(mc, width, height, y, 18);
            setX(x);
        }

        void refresh() {
            ProxyEntry sel = Proxies.selected();
            String selKey = sel == null ? null : sel.name.toLowerCase(Locale.ROOT);
            clearEntries();
            ProxyRow select = null;
            List<ProxyEntry> all = Proxies.all();
            for (ProxyEntry p : all) {
                ProxyRow r = new ProxyRow(p);
                addEntry(r);
                if (p.name.toLowerCase(Locale.ROOT).equals(selKey)) select = r;
            }
            setSelected(select);
        }

        @Override
        public int getRowWidth() {
            return LEFT - 14;
        }

        @Override
        protected int scrollBarX() {
            return getRight() - 6;
        }
    }

    private class ProxyRow extends ObjectSelectionList.Entry<ProxyRow> {
        final ProxyEntry proxy;

        ProxyRow(ProxyEntry proxy) {
            this.proxy = proxy;
        }

        @Override
        public Component getNarration() {
            return Component.literal(proxy.label());
        }

        @Override
        public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
            String typeName = proxy.type.name();
            int tw = font.width(typeName);
            ProxyEntry sel = Proxies.selected();
            boolean selected = sel != null && sel.name.equalsIgnoreCase(proxy.name);
            int mark = Proxies.enabled() ? GREEN : YELLOW;
            int y = getContentYMiddle() - 4;
            g.text(font, fit(proxy.label(), getContentWidth() - tw - 12), getContentX() + 2, y, 0xFFFFFFFF);
            g.text(font, typeName, getContentRight() - tw - 2, y, selected ? mark : 0xFF808080);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            list.setSelected(this);
            Proxies.select(proxy);
            edit(proxy);
            say(tr("Selected") + " " + proxy.label(), GREEN);
            return true;
        }
    }
}
