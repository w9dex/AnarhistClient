package dev.features.chain;

import dev.boot.Ruhtles;
import dev.core.module.Module;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.ui.kit.Animation;
import dev.ui.kit.TextField;
import dev.ui.kit.Theme;
import dev.ui.menu.GlassScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ChainEditorScreen extends GlassScreen {
    private static final float WIDTH = 664;
    private static final float LEFT = 168;
    private static final float MID_X = 184;
    private static final float MID = 262;
    private static final float RIGHT_X = 462;
    private static final float RIGHT = WIDTH - RIGHT_X;
    private static final float BODY_Y = 50;
    private static final float CHAIN_ROW = 32;
    private static final float STEP = 44;
    private static final float STEP_GAP = 12;
    private static final float LIST_Y = BODY_Y + 40;
    private static final float LIST_H = 282;
    private static final float FIELD = 26;
    private static final int RED = 0xFFFF5A5F;

    private final TextField nameField = new TextField("Chain name", 48, c -> c >= 32 && c != 127);
    private final TextField textField = new TextField("", 128, c -> c >= 32 && c != 127);
    private final TextField itemField = new TextField("minecraft item id", 64, c -> c > 32 && c != 127);
    private final TextField countField = new TextField("0", 5, c -> c >= '0' && c <= '9');
    private final TextField secondsField = new TextField("0", 5, c -> c >= '0' && c <= '9');

    private @Nullable Chain chain;
    private Chain.@Nullable Step selected;
    private @Nullable Chain loadedChain;
    private Chain.@Nullable Step loadedStep;
    private Chain.@Nullable Type loadedType;
    private @Nullable Chain armedDelete;
    private float armedAt;
    private boolean dirty;
    private float savedAt;
    private final Animation selectY = new Animation(-1);
    private final Animation selectShown = new Animation(0);

    public ChainEditorScreen(@Nullable Screen parent) {
        super(tr("Task Chain"), parent);
        fields.addAll(List.of(nameField, textField, itemField, countField, secondsField));
        TaskChain module = Ruhtles.MODULES.get(TaskChain.class);
        String want = module.runningName() != null ? module.runningName() : module.selected();
        chain = want == null || want.isBlank() ? null : ChainStore.find(want);
        if (chain == null && !ChainStore.all().isEmpty()) chain = ChainStore.all().getFirst();
        if (chain != null && !chain.steps.isEmpty()) selected = chain.steps.getFirst();
    }

    @Override
    protected float contentWidth() {
        return WIDTH;
    }

    @Override
    protected float contentHeight() {
        return LIST_Y + LIST_H + 46;
    }

    @Override
    public void onClose() {
        writeBack();
        ChainStore.save();
        super.onClose();
    }

    private static TaskChain module() {
        return Ruhtles.MODULES.get(TaskChain.class);
    }

    private void changed() {
        dirty = true;
    }

    @Override
    protected void draw(Renderer2D r, float x, float y) {
        load();
        TaskChain module = module();
        boolean runningThis = chain != null && chain.name.equals(module.runningName());
        String subtitle = module.runningName() != null ? "▶ " + module.statusLine()
            : chain == null ? tr("Make a chain: steps run one after another") : chain.steps.size() + " " + tr("steps") + (chain.loop ? " · " + tr("in a loop") : "");
        header(r, IconFont.GRID, tr("Task Chain"), "", Theme.LABEL, x, y);
        status(r, "sub", fitText(subtitle, 10, 360), module.runningName() != null ? theme.accent : Theme.LABEL, x + 44, y + 25, 10, in(0), false);

        if (chain != null) {
            if (runningThis) {
                button(r, "run", x + WIDTH - 120, y + 2, 120, 28, IconFont.CROSS, tr("Stop"), RED, true, in(0.05f), () -> module.setEnabled(false));
            } else {
                button(r, "run", x + WIDTH - 120, y + 2, 120, 28, IconFont.PLAY, tr("Run"), theme.accent, true, in(0.05f), this::run);
            }
        }

        drawChains(r, x, y + BODY_Y);
        drawSteps(r, x + MID_X, y + BODY_Y);
        drawInspector(r, x + RIGHT_X, y + BODY_Y);

        writeBack();
        if (dirty && time - savedAt > 2.5f) {
            ChainStore.save();
            dirty = false;
            savedAt = time;
        }
    }

    private void run() {
        if (chain == null) return;
        writeBack();
        ChainStore.save();
        dirty = false;
        TaskChain module = module();
        module.select(chain.name);
        Minecraft.getInstance().gui.setScreen(null);
        module.start(chain.name);
    }

    private void drawChains(Renderer2D r, float x, float y) {
        float a = in(0.08f);
        caption(r, tr("Chains"), x, y + 4, a);
        List<Chain> all = ChainStore.all();
        float top = y + 14;
        float maxRows = (LIST_H + 40 - 40) / (CHAIN_ROW + 6);
        int i = 0;
        r.pushClip(x - 4, top - 2, LEFT + 8, maxRows * (CHAIN_ROW + 6) + 2);
        for (Chain c : new ArrayList<>(all)) {
            float cy = top + i * (CHAIN_ROW + 6);
            chainCard(r, c, x, cy, in(0.1f + Math.min(i, 8) * 0.04f));
            i++;
        }
        r.popClip();
        if (all.isEmpty()) {
            r.rect(x, top, LEFT, CHAIN_ROW * 2, RADIUS, Color.multiplyAlpha(PLATE, 0.6f * a));
            r.centeredText(Theme.MEDIUM, tr("No chains yet"), x + LEFT / 2, Theme.textY(Theme.MEDIUM, 9.5f, top + CHAIN_ROW), 9.5f, Color.multiplyAlpha(Theme.MUTED, a));
        }
        button(r, "newchain", x, y + 40 + LIST_H - FIELD + 6, LEFT, FIELD, IconFont.PLUS, tr("New chain"), theme.accent, false, in(0.2f), this::newChain);
    }

    private void chainCard(Renderer2D r, Chain c, float x, float y, float in) {
        if (in <= 0.01f) return;
        boolean isSel = c == chain;
        boolean running = c.name.equals(module().runningName());
        String key = "chain:" + System.identityHashCode(c);
        float del = 18;
        float dx = x + LEFT - del - 6;
        boolean overDelete = over(dx, y + (CHAIN_ROW - del) / 2, del, del);
        float h = hover(key, over(x, y, LEFT, CHAIN_ROW) && !overDelete);
        float lit = hover("lit:" + key, isSel);
        float p = press(key);
        float s = (0.95f + 0.05f * in) * (1 - p * 0.02f);
        float cx = x + LEFT / 2, cy = y + CHAIN_ROW / 2;
        r.pushAlpha(in);
        r.push();
        r.translate(cx + (1 - in) * -12, cy - h);
        r.scale(s, s);
        r.translate(-cx, -cy);
        if (lit > 0.01f) r.shadow(x, y + 2, LEFT, CHAIN_ROW, RADIUS, 14, Color.multiplyAlpha(theme.accent, 0.16f * lit));
        r.rect(x, y, LEFT, CHAIN_ROW, RADIUS, Color.lerp(PLATE, PLATE_HOVER, Math.max(h, lit * 0.6f)));
        r.outline(x, y, LEFT, CHAIN_ROW, RADIUS, 1, Color.lerp(Color.withAlpha(Color.WHITE, 0.04f + 0.04f * h), Color.multiplyAlpha(theme.accent, 0.55f), lit));
        if (lit > 0.01f) r.rect(x + 1, y + 9, 2.5f, (CHAIN_ROW - 18) * lit, 1.25f, theme.accent);
        float tx = x + 12 + lit * 3;
        if (running) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 5);
            r.circle(tx + 3, cy, 3, Color.multiplyAlpha(theme.accent, 0.6f + 0.4f * pulse));
            r.circle(tx + 3, cy, 3 + 3 * pulse, Color.multiplyAlpha(theme.accent, 0.25f * (1 - pulse)));
            tx += 12;
        }
        r.text(Theme.MEDIUM, fitText(c.name, 10.5f, dx - tx - 6), tx, Theme.textY(Theme.MEDIUM, 10.5f, cy - 5), 10.5f, Color.withAlpha(Color.WHITE, 0.75f + 0.25f * Math.max(h, lit)));
        String sub = c.steps.size() + " " + tr("steps") + (c.loop ? " · ∞" : "");
        r.text(Theme.MEDIUM, sub, tx, Theme.textY(Theme.MEDIUM, 8.5f, cy + 7), 8.5f, Theme.MUTED);
        boolean armed = armedDelete == c && time - armedAt < 2.5f;
        float dh = hover("del:" + key, overDelete);
        if (h > 0.05f || dh > 0.05f || armed) {
            float da = Math.max(Math.max(h, dh), armed ? 1 : 0);
            r.rect(dx, y + (CHAIN_ROW - del) / 2, del, del, 6, Color.multiplyAlpha(armed ? RED : 0x14FFFFFF, armed ? 0.25f + 0.2f * dh : da));
            r.icon(IconFont.CROSS, dx + del / 2, cy, 8, Color.lerp(Color.withAlpha(Color.WHITE, 0.4f * da), RED, Math.max(dh, armed ? 1 : 0)), ICON_WEIGHT);
        }
        r.pop();
        r.popAlpha();
        region(x, y, LEFT, CHAIN_ROW, key, () -> {
            writeBack();
            chain = c;
            selected = c.steps.isEmpty() ? null : c.steps.getFirst();
            if (module().runningName() == null) module().select(c.name);
        });
        region(dx, y + (CHAIN_ROW - del) / 2, del, del, "del:" + key, () -> {
            if (armedDelete == c && time - armedAt < 2.5f) {
                if (c.name.equals(module().runningName())) module().setEnabled(false);
                ChainStore.all().remove(c);
                if (chain == c) {
                    chain = ChainStore.all().isEmpty() ? null : ChainStore.all().getFirst();
                    selected = chain == null || chain.steps.isEmpty() ? null : chain.steps.getFirst();
                }
                armedDelete = null;
                changed();
            } else {
                armedDelete = c;
                armedAt = time;
            }
        });
    }

    private void newChain() {
        writeBack();
        Chain c = Chain.example(ChainStore.freeName(tr("Iron pickaxe")));
        ChainStore.all().add(c);
        chain = c;
        selected = c.steps.getFirst();
        module().select(c.name);
        changed();
    }

    private void drawSteps(Renderer2D r, float x, float y) {
        float a = in(0.12f);
        if (chain == null) {
            r.rect(x, y + 14, MID, 120, RADIUS, Color.multiplyAlpha(PLATE, 0.6f * a));
            r.centeredText(Theme.BOLD, tr("No chain picked"), x + MID / 2, Theme.textY(Theme.BOLD, 13, y + 60), 13, Color.multiplyAlpha(Color.WHITE, a));
            r.centeredText(Theme.MEDIUM, tr("Press New chain: it starts with mine, smelt, craft, go home"), x + MID / 2, Theme.textY(Theme.MEDIUM, 9, y + 82), 9,
                Color.multiplyAlpha(Theme.MUTED, a));
            return;
        }
        field(r, nameField, x, y + 4, MID - 120, FIELD, a);
        Chain c = chain;
        toggle(r, "loop", x + MID - 114, y + 4, 114, FIELD, IconFont.COOLDOWN, tr("Loop"), c.loop, theme.accent, a, () -> {
            c.loop = !c.loop;
            changed();
        });

        TaskChain module = module();
        boolean runningThis = c.name.equals(module.runningName());
        List<String> keys = new ArrayList<>();
        for (Chain.Step s : c.steps) keys.add("s" + System.identityHashCode(s));
        float content = c.steps.size() * (STEP + STEP_GAP) + FIELD;
        float top = y + 40;
        float offset = beginList(r, x, top, MID, LIST_H, content);
        float cy = 0;
        float selTop = -1;
        for (int i = 0; i < c.steps.size(); i++) {
            Chain.Step s = c.steps.get(i);
            float sy = top + cy - offset;
            float pr = presence(keys.get(i), true);
            if (s == selected) selTop = cy;
            if (i < c.steps.size() - 1) connector(r, x + 24, sy + STEP, sy + STEP + STEP_GAP, runningThis ? module.mark(i) : TaskChain.Mark.WAITING, edgeFade(sy, STEP + STEP_GAP));
            stepCard(r, c, s, i, x, sy, pr * in(0.16f + Math.min(i, 8) * 0.04f), runningThis ? module.mark(i) : TaskChain.Mark.WAITING, runningThis && i == module.index());
            cy += (STEP + STEP_GAP) * pr;
        }
        button(r, "addstep", x, top + cy - offset, MID, FIELD, IconFont.PLUS, tr("Add step"), theme.accent, false, in(0.24f) * edgeFade(top + cy - offset, FIELD), this::addStep);

        float shown = selectShown.update(selTop >= 0 ? 1 : 0, delta, theme.speed * 0.5f);
        if (selTop >= 0 && (selectY.get() < 0 || shown < 0.05f)) selectY.set(selTop);
        float hy = selectY.update(selTop >= 0 ? selTop : selectY.get(), delta, theme.speed * 0.45f);
        if (shown > 0.01f) {
            float sy = top + hy - offset;
            float alpha = shown * edgeFade(sy, STEP);
            r.outline(x, sy, MID, STEP, RADIUS, 1, Color.multiplyAlpha(theme.accent, 0.6f * alpha));
            r.rect(x + 1, sy + 10, 2.5f, STEP - 20, 1.25f, Color.multiplyAlpha(theme.accent, alpha));
        }
        endList(r);
    }

    private void connector(Renderer2D r, float cx, float y0, float y1, TaskChain.Mark mark, float fade) {
        if (fade <= 0.01f) return;
        int accent = theme.accent;
        r.rect(cx - 1, y0, 2, y1 - y0, 1, Color.withAlpha(Color.WHITE, 0.07f * fade));
        float flow = (time * 18) % 6;
        int color = mark == TaskChain.Mark.DONE ? accent : Color.multiplyAlpha(accent, mark == TaskChain.Mark.RUNNING ? 0.8f : 0.35f);
        for (float d = y0 - 6 + flow; d < y1; d += 6) {
            float s = Math.max(d, y0), e = Math.min(d + 2.5f, y1);
            if (e > s) r.rect(cx - 1, s, 2, e - s, 1, Color.multiplyAlpha(color, fade));
        }
    }

    private void stepCard(Renderer2D r, Chain c, Chain.Step s, int index, float x, float y, float in, TaskChain.Mark mark, boolean current) {
        float fade = edgeFade(y, STEP);
        float alpha = in * fade;
        if (alpha <= 0.01f) return;
        String key = "step:" + System.identityHashCode(s);
        boolean inList = overList();
        float bw = 18;
        float bx = x + MID - 3 * (bw + 3) - 6;
        boolean overButtons = inList && over(bx, y + (STEP - bw) / 2, 3 * (bw + 3), bw);
        float h = hover(key, inList && in > 0.6f && over(x, y, MID, STEP) && !overButtons);
        float showButtons = hover("btns:" + key, inList && over(x, y, MID, STEP));
        float p = press(key);
        float sc = (0.94f + 0.06f * in) * (1 - p * 0.02f);
        float cx = x + MID / 2, cy = y + STEP / 2;
        r.pushAlpha(alpha);
        r.push();
        r.translate(cx + (1 - in) * 14, cy - h);
        r.scale(sc, sc);
        r.translate(-cx, -cy);
        int accent = theme.accent;
        if (current) {
            float breathe = 0.6f + 0.4f * (float) Math.sin(time * 4);
            r.shadow(x, y + 2, MID, STEP, RADIUS, 18, Color.multiplyAlpha(accent, 0.28f * breathe));
        }
        r.rect(x, y, MID, STEP, RADIUS, Color.lerp(PLATE, PLATE_HOVER, h));
        r.outline(x, y, MID, STEP, RADIUS, 1, Color.withAlpha(Color.WHITE, 0.04f + 0.05f * h));

        float ix = x + 24;
        int ring = switch (mark) {
            case DONE -> accent;
            case FAILED -> RED;
            case RUNNING -> accent;
            default -> 0x30FFFFFF;
        };
        r.circle(ix, cy, 14, mark == TaskChain.Mark.DONE ? Color.multiplyAlpha(accent, 0.22f) : 0xFF101013);
        r.circleOutline(ix, cy, 14, 1, ring);
        if (current) {
            float pr = module().progress();
            if (pr < 0) {
                float an = (time * 260) % 360;
                r.arc(ix, cy, 17, an, an + 90, 1.6f, accent);
            } else {
                r.arc(ix, cy, 17, -90, -90 + 360 * Math.max(0.02f, pr), 1.6f, accent);
            }
        }
        if (mark == TaskChain.Mark.DONE) r.icon(IconFont.CHECK, ix, cy, 10, accent, ICON_WEIGHT);
        else ChainIcons.draw(r, s, ix, cy, 11, Color.lerp(0xFFBFBFC6, accent, current ? 1 : h * 0.5f), 1);
        r.rect(ix + 7, cy + 6, 11, 10, 5, 0xFF000000);
        r.centeredText(Theme.MEDIUM, String.valueOf(index + 1), ix + 12.5f, Theme.textY(Theme.MEDIUM, 7, cy + 11), 7, Theme.LABEL);

        float tx = x + 46;
        float textRight = showButtons > 0.05f ? bx - 4 : x + MID - 10;
        r.text(Theme.MEDIUM, fitText(s.title(), 10.5f, textRight - tx), tx + h * 1.5f, Theme.textY(Theme.MEDIUM, 10.5f, cy - 6), 10.5f,
            Color.withAlpha(Color.WHITE, 0.8f + 0.2f * h));
        String sub = current ? module().detail() : tr(s.type.title);
        r.text(Theme.MEDIUM, fitText(sub, 8.5f, textRight - tx), tx, Theme.textY(Theme.MEDIUM, 8.5f, cy + 7), 8.5f,
            current ? Color.multiplyAlpha(accent, 0.9f) : mark == TaskChain.Mark.FAILED ? RED : Theme.MUTED);
        r.pop();

        if (showButtons > 0.02f) {
            float by = y + (STEP - bw) / 2;
            mini(r, key + ":up", bx, by, bw, IconFont.CHEVRON, 180, showButtons * alpha, index > 0, () -> move(c, index, -1));
            mini(r, key + ":down", bx + bw + 3, by, bw, IconFont.CHEVRON, 0, showButtons * alpha, index < c.steps.size() - 1, () -> move(c, index, 1));
            mini(r, key + ":del", bx + 2 * (bw + 3), by, bw, IconFont.CROSS, 0, showButtons * alpha, true, () -> {
                c.steps.remove(s);
                if (selected == s) selected = c.steps.isEmpty() ? null : c.steps.get(Math.min(index, c.steps.size() - 1));
                changed();
            });
        }
        r.popAlpha();
        if (inList && !overButtons) region(x, y, MID, STEP, key, () -> {
            writeBack();
            selected = s;
        });
    }

    private void mini(Renderer2D r, String key, float x, float y, float size, dev.gfx.canvas.Icon icon, float rotation, float alpha, boolean enabled, Runnable action) {
        float h = hover(key, enabled && over(x, y, size, size));
        r.pushAlpha(alpha * (enabled ? 1 : 0.35f));
        r.rect(x, y, size, size, 6, Color.lerp(0x10FFFFFF, 0x26FFFFFF, h));
        r.push();
        if (rotation != 0) r.rotate(rotation, x + size / 2, y + size / 2);
        int color = key.endsWith(":del") ? Color.lerp(Color.withAlpha(Color.WHITE, 0.55f), RED, h) : Color.withAlpha(Color.WHITE, 0.55f + 0.45f * h);
        r.icon(icon, x + size / 2, y + size / 2, 8, color, ICON_WEIGHT);
        r.pop();
        r.popAlpha();
        if (enabled && alpha > 0.5f) region(x, y, size, size, key, action);
    }

    private void move(Chain c, int index, int by) {
        int to = index + by;
        if (to < 0 || to >= c.steps.size()) return;
        Chain.Step s = c.steps.remove(index);
        c.steps.add(to, s);
        changed();
    }

    private void addStep() {
        if (chain == null) return;
        writeBack();
        Chain.Step s = new Chain.Step();
        Chain.Type type = selected == null ? Chain.Type.SMELT : switch (selected.type) {
            case SMELT -> Chain.Type.CRAFT;
            default -> Chain.Type.WAIT;
        };
        defaults(s, type);
        int at = selected == null ? chain.steps.size() : chain.steps.indexOf(selected) + 1;
        chain.steps.add(Math.clamp(at, 0, chain.steps.size()), s);
        selected = s;
        scrollTo(at * (STEP + STEP_GAP), STEP + STEP_GAP + FIELD);
        changed();
    }

    private static void defaults(Chain.Step s, Chain.Type type) {
        s.type = type;
        s.text = "";
        s.item = "";
        s.count = 1;
        s.seconds = 0;
        switch (type) {
            case SMELT -> {
                s.item = "raw_iron";
                s.count = 0;
            }
            case CRAFT -> s.item = "iron_pickaxe";
            case MODULE -> {
                s.text = "AutoFarm";
                s.item = "wheat";
                s.count = 32;
            }
            case COMMAND -> {
                s.text = "/home";
                s.seconds = 3;
            }
            case WAIT -> s.seconds = 5;
            default -> {
            }
        }
    }

    private void drawInspector(Renderer2D r, float x, float y) {
        float a = in(0.16f);
        Chain.Step s = selected;
        if (chain == null || s == null) {
            caption(r, tr("Step"), x, y + 4, a);
            r.rect(x, y + 14, RIGHT, 90, RADIUS, Color.multiplyAlpha(PLATE, 0.6f * a));
            r.centeredText(Theme.MEDIUM, tr("Pick or add a step"), x + RIGHT / 2, Theme.textY(Theme.MEDIUM, 9.5f, y + 59), 9.5f, Color.multiplyAlpha(Theme.MUTED, a));
            return;
        }
        caption(r, tr("What to do"), x, y + 4, a);
        Chain.Type[] types = Chain.Type.values();
        float cell = (RIGHT - 3 * 5) / 4;
        float ch = 40;
        for (int i = 0; i < types.length; i++) {
            Chain.Type type = types[i];
            float cx = x + (i % 4) * (cell + 5);
            float cy = y + 14 + (i / 4) * (ch + 5);
            typeButton(r, type, cx, cy, cell, ch, s.type == type, in(0.18f + i * 0.02f), () -> {
                if (s.type == type) return;
                writeBack();
                defaults(s, type);
                loadedStep = null;
                changed();
            });
        }
        float fy = y + 14 + 2 * (ch + 5) + 2;
        r.text(Theme.REGULAR, fitText(tr(s.type.hint), 8.5f, RIGHT), x + 2, Theme.textY(Theme.REGULAR, 8.5f, fy + 5), 8.5f, Color.multiplyAlpha(Theme.MUTED, a));
        fy += 18;

        float fa = in(0.24f);
        switch (s.type) {
            case SMELT, CRAFT -> {
                caption(r, tr(s.type == Chain.Type.SMELT ? "Item to smelt" : "Item to craft"), x, fy, fa);
                field(r, itemField, x, fy + 8, RIGHT - 70, FIELD, fa);
                caption(r, tr(s.type == Chain.Type.SMELT ? "Amount, 0 = all" : "Amount"), x + RIGHT - 64, fy, fa);
                field(r, countField, x + RIGHT - 64, fy + 8, 64, FIELD, fa);
                fy += 8 + FIELD + 8;
                validation(r, x, fy, Chain.item(s.item) != null, Chain.itemName(s.item), tr("Unknown item"), s.item, fa);
                fy += 30;
                String note = s.type == Chain.Type.SMELT ? tr("Uses a furnace within reach, or places one from the inventory. Fuel: coal, planks, logs")
                    : tr("Uses your recipe book: the recipe must be unlocked. Big recipes use a crafting table within reach or one from the inventory");
                paragraph(r, note, x, fy, fa);
            }
            case MODULE -> {
                caption(r, tr("Module"), x, fy, fa);
                field(r, textField, x, fy + 8, RIGHT, FIELD, fa);
                fy += 8 + FIELD + 6;
                Module m = ModuleTask.find(s.text);
                validation(r, x, fy, m != null, m == null ? "" : m.name, tr("No such module"), "", fa);
                fy += 24;
                caption(r, tr("Until you have"), x, fy, fa);
                field(r, itemField, x, fy + 8, RIGHT - 70, FIELD, fa);
                caption(r, tr("Amount"), x + RIGHT - 64, fy, fa);
                field(r, countField, x + RIGHT - 64, fy + 8, 64, FIELD, fa);
                fy += 8 + FIELD + 8;
                caption(r, tr("Or seconds, when no item"), x, fy, fa);
                field(r, secondsField, x, fy + 8, 90, FIELD, fa);
            }
            case COMMAND -> {
                caption(r, tr("Command"), x, fy, fa);
                field(r, textField, x, fy + 8, RIGHT, FIELD, fa);
                fy += 8 + FIELD + 8;
                caption(r, tr("Wait after, seconds"), x, fy, fa);
                field(r, secondsField, x, fy + 8, 90, FIELD, fa);
            }
            case WAIT -> {
                caption(r, tr("Seconds"), x, fy, fa);
                field(r, secondsField, x, fy + 8, 90, FIELD, fa);
            }
        }
    }

    private void typeButton(Renderer2D r, Chain.Type type, float x, float y, float w, float h, boolean on, float in, Runnable action) {
        if (in <= 0.01f) return;
        String key = "type:" + type;
        float hv = hover(key, over(x, y, w, h));
        float lit = hover("typelit:" + type, on);
        float p = press(key);
        float s = (0.9f + 0.1f * in) * (1 - p * 0.05f) * (1 + 0.03f * lit);
        float cx = x + w / 2, cy = y + h / 2;
        r.pushAlpha(in);
        r.push();
        r.translate(cx, cy - hv);
        r.scale(s, s);
        r.translate(-cx, -cy);
        if (lit > 0.01f) r.shadow(x, y + 2, w, h, RADIUS, 12, Color.multiplyAlpha(theme.accent, 0.25f * lit));
        r.rect(x, y, w, h, RADIUS, Color.lerp(Color.lerp(PLATE, PLATE_HOVER, hv), Color.multiplyAlpha(theme.accent, 0.16f), lit));
        r.outline(x, y, w, h, RADIUS, 1, Color.lerp(Color.withAlpha(Color.WHITE, 0.05f * hv), Color.multiplyAlpha(theme.accent, 0.6f), lit));
        int color = Color.lerp(Color.withAlpha(Color.WHITE, 0.5f + 0.3f * hv), theme.accent, lit);
        r.icon(ChainIcons.icon(type), cx, y + 15, 12 * (1 + 0.12f * lit), color, ICON_WEIGHT);
        r.centeredText(Theme.MEDIUM, fitText(tr(type.title), 7.5f, w - 4), cx, Theme.textY(Theme.MEDIUM, 7.5f, y + 31), 7.5f,
            Color.withAlpha(Color.WHITE, 0.55f + 0.45f * Math.max(hv, lit)));
        r.pop();
        r.popAlpha();
        region(x, y, w, h, key, action);
    }

    private void validation(Renderer2D r, float x, float y, boolean ok, String good, String bad, String itemId, float a) {
        r.pushAlpha(a);
        float tx = x + 2;
        if (ok) {
            Identifier tex = ChainIcons.texture(itemId);
            if (tex != null) {
                r.rect(x, y, 20, 20, 6, 0x10FFFFFF);
                r.texture(tex, x + 2, y + 2, 16, 16, 0, 0, 1, 1, 0, Color.WHITE, false);
                tx = x + 26;
            } else {
                r.icon(IconFont.CHECK, x + 7, y + 10, 9, GREEN, ICON_WEIGHT);
                tx = x + 18;
            }
            r.text(Theme.MEDIUM, fitText(good, 9.5f, RIGHT - (tx - x)), tx, Theme.textY(Theme.MEDIUM, 9.5f, y + 10), 9.5f, GREEN);
        } else {
            r.icon(IconFont.CROSS, x + 7, y + 10, 8, RED, ICON_WEIGHT);
            r.text(Theme.MEDIUM, bad, x + 18, Theme.textY(Theme.MEDIUM, 9.5f, y + 10), 9.5f, RED);
        }
        r.popAlpha();
    }

    private void paragraph(Renderer2D r, String text, float x, float y, float a) {
        float size = 8.5f;
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        float ly = y;
        for (String word : words) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (Theme.REGULAR.width(next, size) > RIGHT && !line.isEmpty()) {
                r.text(Theme.REGULAR, line.toString(), x + 2, Theme.textY(Theme.REGULAR, size, ly + 5), size, Color.multiplyAlpha(Theme.MUTED, a));
                ly += 12;
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) r.text(Theme.REGULAR, line.toString(), x + 2, Theme.textY(Theme.REGULAR, size, ly + 5), size, Color.multiplyAlpha(Theme.MUTED, a));
    }

    private void load() {
        if (chain != loadedChain) {
            loadedChain = chain;
            nameField.text = chain == null ? "" : chain.name;
        }
        Chain.Step s = selected;
        if (s != loadedStep || (s != null && s.type != loadedType)) {
            loadedStep = s;
            loadedType = s == null ? null : s.type;
            for (TextField f : fields) if (f != nameField) f.focused = false;
            if (s == null) return;
            textField.text = s.text;
            itemField.text = s.item;
            countField.text = String.valueOf(s.count);
            secondsField.text = String.valueOf(s.seconds);
        }
    }

    private void writeBack() {
        if (chain != null && chain == loadedChain) {
            String name = nameField.text.strip();
            if (!name.isEmpty() && !name.equals(chain.name)) {
                TaskChain module = module();
                boolean wasSelected = chain.name.equals(module.selected());
                chain.name = name;
                if (wasSelected) module.select(name);
                changed();
            }
        }
        Chain.Step s = selected;
        if (s == null || s != loadedStep) return;
        String before = s.text + "|" + s.item + "|" + s.count + "|" + s.seconds;
        s.text = textField.text.strip();
        s.item = itemField.text.strip().toLowerCase(Locale.ROOT);
        s.count = number(countField.text, s.type == Chain.Type.SMELT ? 0 : 1);
        s.seconds = number(secondsField.text, 0);
        String after = s.text + "|" + s.item + "|" + s.count + "|" + s.seconds;
        if (!before.equals(after)) changed();
    }

    private static int number(String text, int fallback) {
        Integer value = parse(text);
        return value == null ? fallback : Math.max(0, value);
    }

    private static @Nullable Integer parse(String text) {
        try {
            return text.isBlank() || text.equals("-") ? null : Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
