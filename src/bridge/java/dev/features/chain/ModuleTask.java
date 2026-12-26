package dev.features.chain;

import dev.boot.Ruhtles;
import dev.core.module.Module;
import dev.ui.kit.Lang;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

final class ModuleTask extends StepTask {
    private @Nullable Module module;
    private @Nullable Item item;
    private int base;
    private boolean turnedOn;
    private int offTicks;

    ModuleTask(Chain.Step step) {
        super(step);
    }

    static @Nullable Module find(String name) {
        if (Ruhtles.MODULES == null || name.isBlank()) return null;
        String key = name.strip().toLowerCase(Locale.ROOT).replace(" ", "");
        for (Module m : Ruhtles.MODULES.getAll()) {
            if (m.name.toLowerCase(Locale.ROOT).replace(" ", "").equals(key)) return m;
            for (String alias : m.aliases()) if (alias.toLowerCase(Locale.ROOT).replace(" ", "").equals(key)) return m;
        }
        for (Module m : Ruhtles.MODULES.getAll()) if (m.name.toLowerCase(Locale.ROOT).replace(" ", "").startsWith(key)) return m;
        return null;
    }

    @Override
    void start() {
        module = find(step.text);
        item = Chain.item(step.item);
        base = Hands.count(item);
        if (module != null && !(module instanceof TaskChain) && !module.isEnabled()) {
            module.setEnabled(true);
            turnedOn = true;
        }
    }

    private int gathered() {
        return Math.max(0, Hands.count(item) - base);
    }

    @Override
    State tick() {
        if (module == null) return fail(step.text.isBlank() ? "Pick a module" : "No module named " + step.text);
        if (module instanceof TaskChain) return fail("A chain can not run Task Chain");
        if (!step.item.isBlank() && item == null) return fail("Unknown item: " + step.item);
        ticks++;
        if (item != null) {
            detail = gathered() + " / " + Math.max(1, step.count);
            if (gathered() >= Math.max(1, step.count)) return State.DONE;
        } else if (step.seconds > 0) {
            int left = step.seconds - ticks / 20;
            detail = Math.max(0, left) + Lang.tr("s");
            if (left <= 0) return State.DONE;
        }
        if (!module.isEnabled()) {
            if (item == null && step.seconds <= 0) return State.DONE;
            if (++offTicks > 40) return item != null ? fail(Lang.format("%s turned itself off", module.name)) : State.DONE;
        } else {
            offTicks = 0;
        }
        return State.RUNNING;
    }

    @Override
    float progress() {
        if (item != null) return Math.min(1, gathered() / (float) Math.max(1, step.count));
        if (step.seconds > 0) return Math.min(1, ticks / (step.seconds * 20f));
        return -1;
    }

    @Override
    void stop() {
        if (module != null && turnedOn && module.isEnabled()) module.setEnabled(false);
    }
}
