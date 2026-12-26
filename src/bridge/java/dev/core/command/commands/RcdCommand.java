package dev.core.command.commands;

import dev.core.command.Command;
import dev.tools.AimRecorder;

import java.util.Locale;

public class RcdCommand extends Command {

    public RcdCommand() {
        super("rcd", ".rcd [on|off]", "Record the aim and movement tick by tick, with the anticheat's chat lines", "rec");
    }

    @Override
    public void run(String[] args) {
        AimRecorder rec = AimRecorder.get();
        String word = arg(args, 0).toLowerCase(Locale.ROOT);
        boolean start;
        switch (word) {
            case "on", "start" -> start = true;
            case "off", "stop" -> start = false;
            case "" -> start = !rec.isRecording();
            default -> {
                usage(syntax);
                return;
            }
        }
        if (start == rec.isRecording()) {
            info(start ? "Запись уже идёт" : "Запись не идёт");
            return;
        }
        String result = start ? rec.start() : rec.stop();
        if (result.startsWith("could not")) {
            error(result);
            return;
        }
        info(start ? "Запись началась: " + result.replace("recording ", "") : "Запись сохранена: " + result.replace("saved ", ""));
    }

    @Override
    public java.util.List<String[]> suggestions(String[] words, int index) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        String first = index > 0 ? words[0].toLowerCase(java.util.Locale.ROOT) : "";
        if (index == 0) add(out, "on", "start recording your aim", "off", "stop and save the recording");
        return out;
    }
}
