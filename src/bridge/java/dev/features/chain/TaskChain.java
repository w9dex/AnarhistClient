package dev.features.chain;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.PreviewSetting;
import dev.core.module.setting.TextSetting;
import dev.features.afk.AfkGuard;
import dev.gfx.canvas.Renderer2D;
import dev.gfx.canvas.font.IconFont;
import dev.lib.Color;
import dev.ui.hud.Notifications;
import dev.ui.kit.Animation;
import dev.ui.kit.Lang;
import dev.ui.kit.Theme;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class TaskChain extends Module {
    public enum Mark { WAITING, RUNNING, DONE, FAILED, SKIPPED }

    private static @Nullable TaskChain instance;

    private final TextSetting chainName = add(new TextSetting("Chain", "Name of the chain to run; make and change chains in the editor", "", 48, "Iron pickaxe"));
    private final ModeSetting onFail = add(new ModeSetting("On Fail", "Stop: stops the chain. Skip: goes on with the next step. Retry: tries the step again, three times",
        "Retry", List.of("Stop", "Skip", "Retry")));
    private final BooleanSetting report = add(new BooleanSetting("Report", "Writes to the AFK Guard Telegram / Discord when the chain ends or fails", true));
    private final PreviewSetting editor = add(new PreviewSetting("Editor", 34, new EditorButton()));

    private @Nullable Chain chain;
    private @Nullable StepTask task;
    private Mark[] marks = new Mark[0];
    private int index;
    private int round;
    private int retries;
    private long startedAt;
    private long stepStartedAt;
    private @Nullable String lastError;

    public TaskChain() {
        super("Task Chain", "Runs your chains of steps: mine, smelt, craft, walk, stash. Build them in the editor", Category.MISC);
        alias("chain", "tasks");
        instance = this;
    }

    public static @Nullable TaskChain get() {
        return instance;
    }

    @Override
    public boolean savesEnabledState() {
        return false;
    }

    public boolean start(String name) {
        Chain found = ChainStore.find(name);
        if (found == null) return false;
        if (isEnabled()) setEnabled(false);
        chainName.set(found.name);
        setEnabled(true);
        return isEnabled();
    }

    @Override
    protected void onEnable() {
        chain = chainName.isEmpty() ? null : ChainStore.find(chainName.get());
        if (chain == null || chain.steps.isEmpty()) {
            Notifications.push(name, chain == null ? Lang.tr("Pick a chain in the editor first") : Lang.tr("The chain has no steps"), Notifications.Kind.ERROR, null);
            chain = null;
            Minecraft.getInstance().execute(() -> setEnabled(false));
            return;
        }
        marks = new Mark[chain.steps.size()];
        Arrays.fill(marks, Mark.WAITING);
        index = -1;
        round = 1;
        lastError = null;
        startedAt = System.currentTimeMillis();
        next();
    }

    @Override
    protected void onDisable() {
        if (task != null) task.stop();
        task = null;
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        setEnabled(false);
    }

    private void next() {
        if (chain == null) return;
        index++;
        if (index >= chain.steps.size()) {
            if (chain.loop) {
                round++;
                index = 0;
                Arrays.fill(marks, Mark.WAITING);
            } else {
                finish(true, null);
                return;
            }
        }
        retries = 0;
        begin();
    }

    private void begin() {
        if (chain == null) return;
        marks[index] = Mark.RUNNING;
        stepStartedAt = System.currentTimeMillis();
        task = StepTask.of(chain.steps.get(index));
        task.start();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || chain == null || task == null) return;
        if (!mc.player.isAlive()) {
            fail(Lang.tr("You died"));
            return;
        }
        StepTask.State state;
        try {
            state = task.tick();
        } catch (RuntimeException e) {
            state = StepTask.State.FAILED;
            task.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        if (state == StepTask.State.DONE) {
            task.stop();
            marks[index] = Mark.DONE;
            task = null;
            next();
        } else if (state == StepTask.State.FAILED) {
            String why = task.error() == null ? Lang.tr("failed") : task.error();
            task.stop();
            fail(why);
        }
    }

    private void fail(String why) {
        if (chain == null) return;
        lastError = why;
        String stepTitle = chain.steps.get(index).title();
        if (onFail.is("Retry") && retries < 3) {
            retries++;
            Notifications.push(name, Lang.format("%s: %s, trying again (%d/3)", stepTitle, why, retries), Notifications.Kind.INFO, null);
            begin();
            return;
        }
        if (onFail.is("Skip")) {
            marks[index] = Mark.SKIPPED;
            Notifications.push(name, Lang.format("%s: %s, skipped", stepTitle, why), Notifications.Kind.INFO, null);
            task = null;
            next();
            return;
        }
        marks[index] = Mark.FAILED;
        finish(false, stepTitle + ": " + why);
    }

    private void finish(boolean ok, @Nullable String why) {
        String chainTitle = chain == null ? "" : chain.name;
        String time = elapsed();
        if (ok) Notifications.push(name, Lang.format("%s done in %s", chainTitle, time), Notifications.Kind.ON, null);
        else Notifications.push(name, Lang.format("%s stopped: %s", chainTitle, why), Notifications.Kind.ERROR, null);
        AfkGuard guard = AfkGuard.get();
        if (report.isEnabled() && guard != null && guard.isEnabled()) {
            guard.tell("chain", ok ? "✅ " + Lang.format("Chain %s done in %s", chainTitle, time) : "❌ " + Lang.format("Chain %s stopped: %s", chainTitle, why), !ok);
        }
        task = null;
        finished = ok ? Mark.DONE : Mark.FAILED;
        finishedAt = System.currentTimeMillis();
        setEnabled(false);
    }

    private Mark finished = Mark.WAITING;
    private long finishedAt;

    public @Nullable Chain shownChain() {
        if (chain != null && (isEnabled() || System.currentTimeMillis() - finishedAt < 4000)) return chain;
        return null;
    }

    public Mark endMark() {
        return isEnabled() ? Mark.RUNNING : finished;
    }

    public Mark mark(int i) {
        return i >= 0 && i < marks.length ? marks[i] : Mark.WAITING;
    }

    public int index() {
        return index;
    }

    public int round() {
        return round;
    }

    public float progress() {
        return task == null ? (endMark() == Mark.DONE ? 1 : 0) : task.progress();
    }

    public String detail() {
        if (task != null) return task.detail();
        return lastError == null ? "" : lastError;
    }

    public float stepSeconds() {
        return (System.currentTimeMillis() - stepStartedAt) / 1000f;
    }

    public String elapsed() {
        long s = (System.currentTimeMillis() - startedAt) / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    public @Nullable String runningName() {
        return isEnabled() && chain != null ? chain.name : null;
    }

    public String selected() {
        return chainName.get();
    }

    public void select(String name) {
        chainName.set(name);
    }

    public String statusLine() {
        if (chain == null || !isEnabled() || index < 0 || index >= chain.steps.size()) return Lang.tr("No chain is running");
        String d = detail();
        return chain.name + " · " + (index + 1) + "/" + chain.steps.size() + " " + chain.steps.get(index).title() + (d.isEmpty() ? "" : " · " + d)
            + (chain.loop ? " · " + Lang.tr("round") + " " + round : "");
    }

    public String listNames() {
        StringBuilder s = new StringBuilder();
        for (Chain c : ChainStore.all()) s.append(s.isEmpty() ? "" : ", ").append(c.name);
        return s.isEmpty() ? Lang.tr("No chains yet") : s.toString();
    }

    public static void openEditor() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.gui.setScreen(new ChainEditorScreen(mc.gui.screen())));
    }

    private static final class EditorButton implements PreviewSetting.Painter {
        private final Animation hover = new Animation(0);
        private long last;

        @Override
        public void paint(Renderer2D r, float x, float y, float width, float height, float time, float mouseX, float mouseY) {
            long now = System.nanoTime();
            float delta = last == 0 ? 0 : Math.min(0.1f, (now - last) / 1e9f);
            last = now;
            boolean over = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
            float h = hover.update(over ? 1 : 0, delta, 14);
            int accent = Theme.accentNow();
            float bx = x + 2, by = y + 3, bw = width - 4, bh = height - 6;
            r.shadow(bx, by + 2, bw, bh, 9, 14, Color.multiplyAlpha(accent, 0.12f + 0.18f * h));
            r.rect(bx, by, bw, bh, 9, Color.lerp(0xFF0E0E10, 0xFF16161A, h));
            r.horizontalGradient(bx, by, bw, bh, 9, Color.multiplyAlpha(accent, 0.18f + 0.12f * h), Color.withAlpha(accent, 0));
            r.outline(bx, by, bw, bh, 9, 1, Color.multiplyAlpha(accent, 0.3f + 0.4f * h));
            float cy = by + bh / 2;
            float shift = h * 3;
            r.icon(IconFont.GRID, bx + 16, cy, 11, Color.lerp(Color.withAlpha(Color.WHITE, 0.7f), accent, h), 0.07f);
            String label = Lang.tr("Open chain editor");
            r.text(Theme.MEDIUM, label, bx + 30, Theme.textY(Theme.MEDIUM, 10.5f, cy), 10.5f, Color.withAlpha(Color.WHITE, 0.8f + 0.2f * h));
            r.icon(IconFont.ARROW, bx + bw - 14 + shift, cy, 9, Color.withAlpha(Color.WHITE, 0.4f + 0.5f * h), 0.07f);
        }

        @Override
        public boolean press(float mouseX, float mouseY, int button) {
            openEditor();
            return true;
        }
    }
}
