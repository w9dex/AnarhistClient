package dev.lib;

import dev.boot.Ruhtles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

public final class Trace {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/trace");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final long MAX_SIZE = 16L << 20;
    private static final long FREEZE_MS = 5000;
    private static OutputStream out;
    private static Path file;
    private static volatile long lastTick = System.currentTimeMillis();
    private static boolean installed;

    private Trace() {
    }

    public static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("logs");
    }

    public static synchronized void install() {
        if (installed) return;
        installed = true;
        try {
            Path dir = folder();
            Files.createDirectories(dir);
            file = dir.resolve("trace.log");
            if (Files.exists(file)) Files.move(file, dir.resolve("trace-previous.log"), StandardCopyOption.REPLACE_EXISTING);
            out = new FileOutputStream(file.toFile(), true);
        } catch (IOException e) {
            LOGGER.warn("Trace: could not open the trace file, only the game log gets it", e);
        }
        header();
        lastCrash();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            error("uncaught", "in thread " + thread.getName(), error);
            if (previous != null) previous.uncaughtException(thread, error);
        });
        Runtime.getRuntime().addShutdownHook(new Thread(() -> log("client", "JVM shutting down"), "ruhtles trace shutdown"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> lastTick = System.currentTimeMillis());
        Thread watchdog = new Thread(Trace::watch, "ruhtles trace watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    public static void log(String area, String message) {
        write("INFO ", area, message);
        LOGGER.info("[{}] {}", area, message);
    }

    public static void warn(String area, String message) {
        write("WARN ", area, message);
        LOGGER.warn("[{}] {}", area, message);
    }

    public static void error(String area, String message, Throwable error) {
        StringWriter stack = new StringWriter();
        error.printStackTrace(new PrintWriter(stack));
        write("ERROR", area, message + "\n" + stack);
        LOGGER.error("[{}] {}", area, message, error);
    }

    private static synchronized void write(String level, String area, String message) {
        if (out == null) return;
        try {
            String line = LocalDateTime.now().format(TIME) + " " + level + " [" + Thread.currentThread().getName() + "] [" + area + "] " + message + "\n";
            out.write(line.getBytes(StandardCharsets.UTF_8));
            out.flush();
            if (Files.size(file) > MAX_SIZE) {
                out.close();
                Files.move(file, file.resolveSibling("trace-old.log"), StandardCopyOption.REPLACE_EXISTING);
                out = new FileOutputStream(file.toFile(), true);
            }
        } catch (IOException ignored) {
        }
    }

    private static void header() {
        Runtime runtime = Runtime.getRuntime();
        String mod = FabricLoader.getInstance().getModContainer(Ruhtles.MOD_ID).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        String minecraft = FabricLoader.getInstance().getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        log("system", "ruhtles " + mod + " on Minecraft " + minecraft + ", " + (FabricLoader.getInstance().isDevelopmentEnvironment() ? "development" : "release"));
        log("system", System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch")
                + ", " + runtime.availableProcessors() + " cores, max heap " + (runtime.maxMemory() >> 20) + " MB");
        log("system", "Java " + System.getProperty("java.version") + " " + System.getProperty("java.vendor") + " " + System.getProperty("java.vm.name")
                + ", args " + ManagementFactory.getRuntimeMXBean().getInputArguments());
        log("system", "game dir " + FabricLoader.getInstance().getGameDir().toAbsolutePath() + ", locale " + Locale.getDefault()
                + ", mods " + FabricLoader.getInstance().getAllMods().size());
    }

    private static void lastCrash() {
        Path game = FabricLoader.getInstance().getGameDir();
        newest(game, "hs_err_pid").ifPresent(path -> {
            try {
                String frame = Files.readAllLines(path, StandardCharsets.ISO_8859_1).stream().filter(line -> line.startsWith("# Problematic frame:")
                        || line.startsWith("# C ") || line.startsWith("# J ") || line.startsWith("# V ") || line.contains("EXCEPTION_") || line.contains("SIGSEGV"))
                        .limit(4).reduce("", (a, b) -> a + " | " + b);
                warn("crash", "native crash file " + path.getFileName() + " from " + Files.getLastModifiedTime(path) + frame);
            } catch (IOException ignored) {
            }
        });
        newest(game.resolve("crash-reports"), "crash-").ifPresent(path -> {
            try {
                String description = Files.readAllLines(path, StandardCharsets.UTF_8).stream().filter(line -> line.startsWith("Description:")
                        || line.startsWith("java.") || line.contains("Exception")).limit(3).reduce("", (a, b) -> a + " | " + b);
                warn("crash", "crash report " + path.getFileName() + " from " + Files.getLastModifiedTime(path) + description);
            } catch (IOException ignored) {
            }
        });
    }

    private static java.util.Optional<Path> newest(Path dir, String prefix) {
        if (!Files.isDirectory(dir)) return java.util.Optional.empty();
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.getFileName().toString().startsWith(prefix))
                    .max(Comparator.comparingLong(p -> p.toFile().lastModified()));
        } catch (IOException e) {
            return java.util.Optional.empty();
        }
    }

    private static void watch() {
        long reported = 0;
        while (true) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                return;
            }
            long stale = System.currentTimeMillis() - lastTick;
            if (stale < FREEZE_MS) {
                if (reported > 0) log("freeze", "the game runs again after " + stale + " ms");
                reported = 0;
                continue;
            }
            if (lastTick == 0 || System.currentTimeMillis() - reported < 10_000) continue;
            reported = System.currentTimeMillis();
            StringBuilder dump = new StringBuilder("no tick for " + stale + " ms, the render thread is at:");
            for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                String name = entry.getKey().getName();
                if (!name.equals("Render thread") && !name.startsWith("Ruhtles Chromium") && !name.startsWith("AWT-EventQueue")) continue;
                dump.append("\n  ").append(name).append(" (").append(entry.getKey().getState()).append(")");
                StackTraceElement[] stack = entry.getValue();
                for (int i = 0; i < Math.min(stack.length, 40); i++) dump.append("\n    at ").append(stack[i]);
            }
            warn("freeze", dump.toString());
        }
    }
}
