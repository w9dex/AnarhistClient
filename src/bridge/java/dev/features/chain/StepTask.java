package dev.features.chain;

import dev.ui.kit.Lang;
import org.jspecify.annotations.Nullable;

abstract class StepTask {
    enum State { RUNNING, DONE, FAILED }

    protected final Chain.Step step;
    protected String detail = "";
    protected @Nullable String error;
    protected int ticks;

    StepTask(Chain.Step step) {
        this.step = step;
    }

    static StepTask of(Chain.Step step) {
        return switch (step.type) {
            case SMELT -> new SmeltTask(step);
            case CRAFT -> new CraftTask(step);
            case MODULE -> new ModuleTask(step);
            case COMMAND -> new CommandTask(step);
            case WAIT -> new WaitTask(step);
        };
    }

    abstract void start();

    abstract State tick();

    void stop() {
    }

    float progress() {
        return -1;
    }

    String detail() {
        return detail;
    }

    @Nullable String error() {
        return error;
    }

    protected State fail(String why) {
        error = Lang.tr(why);
        return State.FAILED;
    }

    static final class CommandTask extends StepTask {
        private int wait;

        CommandTask(Chain.Step step) {
            super(step);
        }

        @Override
        void start() {
            String line = step.text.strip();
            if (line.startsWith("/")) line = line.substring(1).strip();
            var connection = Hands.mc().getConnection();
            if (!line.isEmpty() && connection != null) connection.sendCommand(line);
            wait = Math.max(1, step.seconds) * 20;
            detail = "/" + line;
        }

        @Override
        State tick() {
            if (step.text.isBlank()) return fail("The command is empty");
            return ++ticks >= wait ? State.DONE : State.RUNNING;
        }

        @Override
        float progress() {
            return Math.min(1, ticks / (float) Math.max(1, wait));
        }
    }

    static final class WaitTask extends StepTask {
        WaitTask(Chain.Step step) {
            super(step);
        }

        @Override
        void start() {
        }

        @Override
        State tick() {
            int total = Math.max(1, step.seconds) * 20;
            detail = Math.max(0, (total - ticks + 19) / 20) + Lang.tr("s");
            return ++ticks >= total ? State.DONE : State.RUNNING;
        }

        @Override
        float progress() {
            return Math.min(1, ticks / (float) (Math.max(1, step.seconds) * 20));
        }
    }
}
