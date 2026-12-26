package dev.core.hide;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * One-shot, best-effort wipe of anything that names the client. Truncates {@code logs/latest.log} and
 * {@code logs/debug.log} and deletes crash reports that mention the client, Baritone or the {@code dev.} package.
 *
 * <p>The active {@code latest.log} is held open by the logger, so it usually cannot be deleted; its content is
 * truncated in place instead. Every IO error is swallowed: this is a tidy-up, never a hard requirement.
 */
public final class LogCleaner {
    private static final String[] NEEDLES = { "ruhtles", "baritone", "dev." };

    private LogCleaner() {
    }

    public static void clean(Path gameDir) {
        if (gameDir == null) return;
        truncate(gameDir.resolve("logs").resolve("latest.log"));
        truncate(gameDir.resolve("logs").resolve("debug.log"));
        wipeCrashReports(gameDir.resolve("crash-reports"));
    }

    private static void truncate(Path file) {
        try {
            if (Files.isRegularFile(file)) Files.write(file, new byte[0]);
        } catch (IOException ignored) {
        }
    }

    private static void wipeCrashReports(Path folder) {
        if (!Files.isDirectory(folder)) return;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path report : (Iterable<Path>) files::iterator) {
                if (!Files.isRegularFile(report)) continue;
                try {
                    String name = report.getFileName().toString().toLowerCase(Locale.ROOT);
                    boolean hit = name.endsWith(".txt") && mentionsClient(report);
                    if (hit) Files.deleteIfExists(report);
                } catch (IOException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    private static boolean mentionsClient(Path report) throws IOException {
        String body = Files.readString(report, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        for (String needle : NEEDLES) {
            if (body.contains(needle)) return true;
        }
        return false;
    }
}
