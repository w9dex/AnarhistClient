package dev.scripting;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Timers of the scripts ({@code every(ms)}, {@code after(ms)}), run on the game thread at the end of each client tick,
 * so their resolution is one tick (50 ms). A timer owned by a module only fires while that module is on: a repeating one
 * waits, a one-shot one is dropped.
 */
public final class ScriptScheduler {
    public static final class Task {
        final String script;
        final @Nullable ScriptModule guard;
        final long period;
        final Runnable action;
        long due;
        boolean cancelled;

        Task(String script, @Nullable ScriptModule guard, long delay, long period, Runnable action) {
            this.script = script;
            this.guard = guard;
            this.period = period;
            this.action = action;
            this.due = System.currentTimeMillis() + Math.max(0, delay);
        }

        public void cancel() {
            cancelled = true;
        }
    }

    private final List<Task> tasks = new ArrayList<>();
    private final List<Task> pending = new ArrayList<>();

    public synchronized Task schedule(String script, @Nullable ScriptModule guard, long delay, long period, Runnable action) {
        Task task = new Task(script, guard, delay, period, action);
        pending.add(task);
        return task;
    }

    public synchronized void cancel(String script) {
        for (Task task : tasks) if (task.script.equals(script)) task.cancelled = true;
        pending.removeIf(task -> task.script.equals(script));
    }

    void tick() {
        synchronized (this) {
            tasks.addAll(pending);
            pending.clear();
        }
        if (tasks.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Iterator<Task> it = tasks.iterator(); it.hasNext(); ) {
            Task task = it.next();
            if (task.cancelled) {
                it.remove();
                continue;
            }
            if (now < task.due) continue;
            if (task.guard != null && !task.guard.isEnabled()) {
                if (task.period <= 0) it.remove();
                else task.due = now + task.period;
                continue;
            }
            try {
                task.action.run();
            } catch (Throwable t) {
                ScriptManager.get().runtimeError(task.script, task.guard, task.period > 0 ? "every" : "after", t);
                it.remove();
                continue;
            }
            if (task.period <= 0) it.remove();
            else task.due = Math.max(task.due + task.period, now);
        }
    }
}
