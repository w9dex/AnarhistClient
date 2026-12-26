package dev.core.command.commands;

import dev.core.command.Command;
import dev.optimization.FrameProfiler;

import java.util.List;
import java.util.Locale;

/** Turns the frame profiler on and off and reads out which modules cost the most. */
public class ProfileCommand extends Command {
    private static final int SHOWN = 8;

    public ProfileCommand() {
        super("profile", ".profile <start|stop|show>", "Measures which modules cost the most per frame", "fps", "perf");
    }

    @Override
    public void run(String[] args) {
        switch (arg(args, 0).toLowerCase(Locale.ROOT)) {
            case "", "show" -> show();
            case "start", "on" -> {
                FrameProfiler.start();
                info("Measuring. Play the way that feels slow, then run .profile show");
            }
            case "stop", "off" -> {
                boolean was = FrameProfiler.running();
                FrameProfiler.stop();
                if (was) show();
                else info("The profiler was not running");
            }
            default -> usage(syntax);
        }
    }

    private void show() {
        if (FrameProfiler.frames() == 0) {
            info(FrameProfiler.running() ? "Measuring, no frame finished yet" : "Nothing measured yet. Start with .profile start");
            return;
        }
        List<FrameProfiler.Row> rows = FrameProfiler.top(SHOWN);
        info(String.format(Locale.ROOT, "%d frames over %.1fs, modules cost %.2f ms of an average frame:",
            FrameProfiler.frames(), FrameProfiler.seconds(), FrameProfiler.totalMillisPerFrame()));
        for (FrameProfiler.Row row : rows) {
            info(String.format(Locale.ROOT, "  %-22s %6.3f ms  %3d%%  %d calls/frame",
                row.name(), row.millisPerFrame(), Math.round(row.share() * 100), row.callsPerFrame()));
        }
        if (FrameProfiler.running()) info("Still measuring. .profile stop when you are done");
    }
}
