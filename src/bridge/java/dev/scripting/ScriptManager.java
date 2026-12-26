package dev.scripting;

import dev.boot.Ruhtles;
import dev.game.ChatUtil;
import dev.scripting.engine.KotlinEngine;
import dev.ui.hud.Notifications;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * User scripts: Kotlin {@code .kts} files in {@code <gameDir>/ruhtles/scripts}, each declaring modules through the DSL
 * in dev.scripting.api. Scripts compile on one background thread (results cached by content hash), run and register
 * their modules on the game thread. Everything that changes state notifies the listeners on the game thread.
 */
public final class ScriptManager {
    public enum Status { NOT_LOADED, COMPILING, OK, ERROR }

    public record ScriptDiagnostic(int line, int column, String severity, String message) {
    }

    public record ScriptResult(Status status, List<ScriptDiagnostic> diagnostics, List<String> modules, long compiledAt) {
        public ScriptResult {
            diagnostics = List.copyOf(diagnostics);
            modules = List.copyOf(modules);
        }
    }

    private record Compile(@Nullable KotlinEngine.Compiled compiled, List<ScriptDiagnostic> diagnostics) {
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles-scripts");
    private static final String EXTENSION = ".kts";
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_\\- ]{1,64}");
    private static final ScriptResult NONE = new ScriptResult(Status.NOT_LOADED, List.of(), List.of(), 0);
    private static final String[] EXAMPLES = { "FastBridge", "AutoTotemLite", "PlayerBoxes", "ChatResponder", "BaritoneGoto", "Waypoints", "Tracers", "QuickMenu" };
    private static final ScriptManager INSTANCE = new ScriptManager();

    public static ScriptManager get() {
        return INSTANCE;
    }

    private final Path dir = FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("scripts");
    /**
     * The compiler's classpath cache (re-extracted mod jars). Deliberately OUTSIDE the ruhtles data folder, in the
     * system temp dir, so the data folder never holds the open jar handles the Kotlin compiler keeps: that lets
     * {@code .unhook} move the whole ruhtles folder away cleanly while the game runs. It is rebuildable, non-sensitive
     * and is never stashed.
     */
    private final Path cacheDir = java.nio.file.Paths.get(System.getProperty("java.io.tmpdir", ".")).resolve("kotlin-cache");
    private final Map<String, ScriptResult> results = new ConcurrentHashMap<>();
    private final Map<String, List<ScriptModule>> loaded = new ConcurrentHashMap<>();
    private final Map<String, KotlinEngine.Compiled> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> generations = new ConcurrentHashMap<>();
    private final Map<String, Long> seen = new ConcurrentHashMap<>();
    private final Set<ScriptModule> failed = ConcurrentHashMap.newKeySet();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final ScriptScheduler scheduler = new ScriptScheduler();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ruhtles-script-compiler");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private volatile @Nullable List<File> classpath;
    private volatile @Nullable String engineError;
    private volatile @Nullable Thread watchdog;
    private volatile boolean stopped;
    private @Nullable String loading;
    private @Nullable List<ScriptModule> declared;
    private boolean initialized;
    private int watchTicks;

    private ScriptManager() {
    }

    // ---------------------------------------------------------------- public API

    public Path dir() {
        return dir;
    }

    public List<String> names() {
        List<String> names = new ArrayList<>();
        if (!Files.isDirectory(dir)) return names;
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(EXTENSION))
                .map(path -> stripExtension(path.getFileName().toString()))
                .filter(name -> clean(name) != null)
                .forEach(names::add);
        } catch (IOException e) {
            LOGGER.warn("Could not list scripts in {}", dir, e);
        }
        names.sort(Comparator.comparing(name -> name.toLowerCase(Locale.ROOT)));
        return names;
    }

    public String read(String name) {
        String clean = clean(name);
        if (clean == null) return "";
        try {
            Path file = file(clean);
            return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            LOGGER.warn("Could not read script {}", clean, e);
            return "";
        }
    }

    public void save(String name, String text) {
        String clean = clean(name);
        if (clean == null) {
            LOGGER.warn("Not a valid script name: {}", name);
            return;
        }
        try {
            write(file(clean), text == null ? "" : text);
        } catch (IOException e) {
            LOGGER.error("Could not save script {}", clean, e);
            putResult(clean, new ScriptResult(Status.ERROR, List.of(new ScriptDiagnostic(0, 0, "ERROR",
                "Could not save the file: " + e.getMessage())), moduleNames(clean), System.currentTimeMillis()));
            changed();
            return;
        }
        reload(clean);
    }

    public boolean create(String name) {
        String clean = clean(name);
        if (clean == null || Files.exists(file(clean))) return false;
        try {
            write(file(clean), template().replace("MyModule", clean.replaceAll("[^\\p{L}\\p{N}_]", "")));
        } catch (IOException e) {
            LOGGER.error("Could not create script {}", clean, e);
            return false;
        }
        reload(clean);
        return true;
    }

    public boolean delete(String name) {
        String clean = clean(name);
        if (clean == null) return false;
        generations.merge(clean, 1L, Long::sum);
        try {
            if (!Files.deleteIfExists(file(clean))) return false;
        } catch (IOException e) {
            LOGGER.error("Could not delete script {}", clean, e);
            return false;
        }
        seen.remove(clean);
        onGame(() -> {
            unload(clean, false);
            results.remove(clean);
            changed();
        });
        return true;
    }

    public boolean rename(String from, String to) {
        String a = clean(from);
        String b = clean(to);
        if (a == null || b == null || a.equals(b) || !Files.isRegularFile(file(a)) || Files.exists(file(b))) return false;
        generations.merge(a, 1L, Long::sum);
        try {
            Files.move(file(a), file(b));
        } catch (IOException e) {
            LOGGER.error("Could not rename script {} to {}", a, b, e);
            return false;
        }
        seen.remove(a);
        onGame(() -> {
            unload(a, true);
            results.remove(a);
            changed();
            reload(b);
        });
        return true;
    }

    public CompletableFuture<ScriptResult> reload(String name) {
        CompletableFuture<ScriptResult> future = new CompletableFuture<>();
        String clean = clean(name);
        if (clean == null) {
            future.complete(NONE);
            return future;
        }
        long generation = generations.merge(clean, 1L, Long::sum);
        Path file = file(clean);
        if (!Files.isRegularFile(file)) {
            onGame(() -> {
                unload(clean, false);
                results.remove(clean);
                changed();
                future.complete(result(clean));
            });
            return future;
        }

        String text = read(clean);
        permissions.put(clean, parsePermissions(text));
        seen.put(clean, modified(file));
        putResult(clean, new ScriptResult(Status.COMPILING, List.of(), moduleNames(clean), result(clean).compiledAt()));
        changed();

        trace(clean + ": queued for compile (generation " + generation + ")");
        try {
            worker.execute(() -> {
                Compile compile;
                compileStarted.put(clean, System.currentTimeMillis());
                try {
                    compile = compile(clean, text);
                    warmed = true;
                } catch (Throwable t) {
                    compile = new Compile(null, List.of(new ScriptDiagnostic(0, 0, "ERROR", "The compiler failed: " + t)));
                }
                Compile done = compile;
                trace(clean + ": compiled " + (done.compiled() != null ? "ok" : "with errors") + ", posting to the game thread");
                onGame(() -> finish(clean, generation, done, future));
            });
        } catch (Throwable t) {
            finish(clean, generation, new Compile(null, List.of(new ScriptDiagnostic(0, 0, "ERROR", "Could not start compiling: " + t))), future);
        }
        return future;
    }

    public void reloadAll() {
        List<String> names = names();
        for (String name : names) reload(name);
        onGame(() -> {
            for (String name : new ArrayList<>(loaded.keySet())) {
                if (!names.contains(name)) unload(name, false);
            }
            results.keySet().removeIf(name -> !names.contains(name));
            changed();
        });
    }

    public ScriptResult result(String name) {
        String clean = clean(name);
        return clean == null ? NONE : results.getOrDefault(clean, NONE);
    }

    public void addListener(Runnable onChange) {
        listeners.add(onChange);
    }

    public String template() {
        return """
            // A Ruhtles script: Kotlin. Docs: README.md in this folder.
            // Each module(...) block shows up in ClickGUI like a normal module; settings save in configs.

            module("MyModule", "What it does", Category.MISC) {
                val speed = number("Speed", 2.0, 0.5, 5.0, 0.5)
                val swing = bool("Swing", true)
                val mode = mode("Mode", "Fast", "Fast", "Legit")
                val color = color("Color", 0xFF7AA2F7)

                onEnable { chat("on, mode ${mode()}") }
                onDisable { chat("off") }

                onTick {
                    if (swing() && player.onGround() && mode() == "Fast") {
                        // runs every game tick (20 per second)
                    }
                }

                onRender2D { r ->
                    r.label("Speed ${speed()}", 6f, 6f, 10f, color.color)
                }
            }
            """;
    }

    // ---------------------------------------------------------------- for the DSL and the client

    /** Called once the game has started: creates the folder (with examples on first run) and loads every script. */
    public void init() {
        if (initialized) return;
        initialized = true;
        boolean firstRun = !Files.isDirectory(dir);
        try {
            Files.createDirectories(dir);
            updateReadme();
            if (firstRun) {
                for (String example : EXAMPLES) copyResource("examples/" + example + EXTENSION, dir.resolve(example + EXTENSION), false);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not prepare {}", dir, e);
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            drainGameQueue();
            dev.core.module.ModuleLocks.tick();
            checkTimeouts();
            scheduler.tick();
            if (++watchTicks >= 20) {
                watchTicks = 0;
                watch();
            }
        });
        startWatchdog();
        reloadAll();
    }

    public ScriptScheduler scheduler() {
        return scheduler;
    }

    /** The script whose body is running right now (game thread), null otherwise. */
    public @Nullable String loadingScript() {
        return loading;
    }

    /** A module(...) call of the script being loaded. */
    public void declare(ScriptModule module) {
        if (declared == null || !module.script.equals(loading)) {
            throw new IllegalStateException("module(...) can only be called while the script loads, not from a handler");
        }
        declared.add(module);
    }

    public void runtimeError(ScriptModule module, String where, Throwable error) {
        runtimeError(module.script, module, where, error);
    }

    public void runtimeError(String script, @Nullable ScriptModule module, String where, Throwable error) {
        if (module != null && !failed.add(module)) return;
        Throwable cause = unwrap(error);
        LOGGER.warn("Script {} failed in {}{}", script, module == null ? "" : module.name + ".", where, cause);
        onGame(() -> {
            ScriptDiagnostic diagnostic = locate(script, cause, "Runtime error in " + (module == null ? "" : module.name + " ") + where + ": ");
            ScriptResult previous = result(script);
            List<ScriptDiagnostic> diagnostics = new ArrayList<>(previous.diagnostics());
            diagnostics.add(diagnostic);
            putResult(script, new ScriptResult(Status.ERROR, diagnostics, previous.modules(), previous.compiledAt()));
            String line = diagnostic.line() > 0 ? " (line " + diagnostic.line() + ")" : "";
            ChatUtil.send(ChatUtil.prefix("script").append(Component.literal(script + line + ": " + cause).withStyle(ChatFormatting.RED)));
            Notifications.push(script, (module == null ? where : module.name + " turned off") + line, Notifications.Kind.ERROR, null);
            changed();
        });
    }

    // ---------------------------------------------------------------- sandbox, commands, data

    private final Map<String, Set<String>> permissions = new ConcurrentHashMap<>();
    private final Map<String, List<dev.core.command.Command>> commands = new ConcurrentHashMap<>();
    private volatile long watchdogMs = 2000;
    private volatile @Nullable ScriptModule running;
    private volatile String runningWhere = "";
    private volatile long runningSince;
    private volatile Thread runningThread;
    private static final Pattern PERMISSIONS = Pattern.compile("@file:Permissions\\(([^)]*)\\)");
    private static final Pattern IMPORT = Pattern.compile("@file:Import\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");

    /** Runs on the game thread: now when already there, else on the next client tick. */
    public void runOnGame(Runnable runnable) {
        onGame(runnable);
    }

    /** A handler slower than this (ms) turns its module off. */
    public long watchdogMs() {
        return watchdogMs;
    }

    public void setWatchdogMs(long ms) {
        watchdogMs = Math.max(50, ms);
    }

    void handlerStarted(ScriptModule module, String where) {
        running = module;
        runningWhere = where;
        runningThread = Thread.currentThread();
        runningSince = System.nanoTime();
    }

    void handlerFinished() {
        running = null;
    }

    /** Warns (with the stuck stack) when a handler hangs; a Java thread can't be stopped safely, so it only reports. */
    private void startWatchdog() {
        Thread thread = new Thread(() -> {
            ScriptModule reported = null;
            while (true) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    return;
                }
                ScriptModule module = running;
                if (module == null) {
                    reported = null;
                    continue;
                }
                long ms = (System.nanoTime() - runningSince) / 1_000_000;
                if (ms > watchdogMs * 2 && reported != module) {
                    reported = module;
                    Thread stuck = runningThread;
                    Throwable where = new IllegalStateException("handler " + module.name + "." + runningWhere + " is running for " + ms + " ms");
                    if (stuck != null) where.setStackTrace(stuck.getStackTrace());
                    LOGGER.error("Script {} looks stuck", module.script, where);
                    trace(module.script + ": " + where.getMessage());
                }
            }
        }, "ruhtles-script-watchdog");
        thread.setDaemon(true);
        watchdog = thread;
        thread.start();
    }

    /**
     * Panic shutdown ({@code .unhook}): stops the background compiler and watchdog threads and drops the compile cache
     * and classpath, then disposes the Kotlin compiler so its open jar handles are released. The classpath cache lives
     * outside the data folder ({@link #cacheDir}), so this is only belt-and-braces for the move; it also stops scripts
     * recompiling for the rest of the (now silent) session.
     */
    public void shutdown() {
        if (stopped) return;
        stopped = true;
        try {
            worker.shutdownNow();
        } catch (Throwable ignored) {
        }
        try {
            Thread w = watchdog;
            if (w != null) w.interrupt();
        } catch (Throwable ignored) {
        }
        try {
            cache.clear();
            classpath = null;
        } catch (Throwable ignored) {
        }
        // Belt-and-braces: release the Kotlin compiler's open classpath jar handles (now kept outside the data folder).
        try {
            dev.scripting.engine.KotlinEngine.shutdown();
        } catch (Throwable ignored) {
        }
    }

    /** Permissions a script asked for in its header: @file:Permissions("net", "files"). */
    public boolean permitted(String script, String permission) {
        return permissions.getOrDefault(script, Set.of()).contains(permission);
    }

    public void require(String script, String permission) {
        if (!permitted(script, permission)) {
            throw new SecurityException("script " + script + " needs @file:Permissions(\"" + permission + "\") at the top");
        }
    }

    private static Set<String> parsePermissions(String text) {
        Set<String> out = new java.util.HashSet<>();
        var matcher = PERMISSIONS.matcher(text);
        while (matcher.find()) {
            var quoted = QUOTED.matcher(matcher.group(1));
            while (quoted.find()) out.add(quoted.group(1).trim().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    /** The text of the scripts this one imports, so the compile cache notices when they change. */
    private String importedText(String text) {
        StringBuilder out = new StringBuilder();
        var matcher = IMPORT.matcher(text);
        while (matcher.find()) {
            var quoted = QUOTED.matcher(matcher.group(1));
            while (quoted.find()) {
                Path file = dir.resolve(quoted.group(1)).normalize();
                if (!file.startsWith(dir)) continue;
                try {
                    out.append('\0').append(Files.readString(file, StandardCharsets.UTF_8));
                } catch (IOException ignored) {
                }
            }
        }
        return out.toString();
    }

    /** A chat command of a script, removed when the script unloads. */
    public boolean addCommand(String script, dev.core.command.Command command) {
        if (Ruhtles.COMMANDS == null || !Ruhtles.COMMANDS.register(command)) return false;
        commands.computeIfAbsent(script, k -> new CopyOnWriteArrayList<>()).add(command);
        return true;
    }

    /** scripts/.data/<script>.json: the persistent storage of a script. */
    public Path dataFile(String script) {
        return dir.resolve(".data").resolve(script + ".json");
    }

    /** scripts/.files/<script>/: the folder a script may read and write (with the "files" permission). */
    public Path filesDir(String script) {
        return dir.resolve(".files").resolve(script);
    }

    /** Everything a script set up besides modules: timers, commands, its open screen. */
    private void cleanup(String name) {
        scheduler.cancel(name);
        List<dev.core.command.Command> list = commands.remove(name);
        if (list != null && Ruhtles.COMMANDS != null) for (dev.core.command.Command command : list) Ruhtles.COMMANDS.unregister(command);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null && mc.gui.screen() instanceof ScriptScreen screen && screen.script.equals(name)) mc.gui.setScreen(null);
    }

    // ---------------------------------------------------------------- internals

    private Compile compile(String name, String text) {
        String hash = hash(text + importedText(text));
        KotlinEngine.Compiled cached = cache.get(hash);
        if (cached != null) return new Compile(cached, List.of());
        String broken = engineError;
        if (broken != null) return new Compile(null, List.of(new ScriptDiagnostic(0, 0, "ERROR", broken)));

        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(ScriptManager.class.getClassLoader());
        long started = System.currentTimeMillis();
        try {
            if (classpath == null) {
                trace("building the compiler classpath");
                classpath = ScriptClasspath.build(cacheDir);
                trace("classpath: " + classpath.size() + " entries in " + (System.currentTimeMillis() - started) + " ms");
            }
            trace(name + ": compiling");
            KotlinEngine.Outcome outcome = KotlinEngine.compile(name, text, classpath);
            LOGGER.info("Compiled script {} in {} ms", name, System.currentTimeMillis() - started);
            if (outcome.compiled != null) {
                if (cache.size() > 64) cache.clear();
                cache.put(hash, outcome.compiled);
            }
            return new Compile(outcome.compiled, outcome.diagnostics);
        } catch (LinkageError e) {
            engineError = "The Kotlin script engine could not start: " + e;
            LOGGER.error("Kotlin script engine unavailable", e);
            return new Compile(null, List.of(new ScriptDiagnostic(0, 0, "ERROR", engineError)));
        } catch (Throwable e) {
            trace(name + ": compiler crashed: " + e);
            LOGGER.error("Compiler crashed on script {}", name, e);
            return new Compile(null, List.of(new ScriptDiagnostic(0, 0, "ERROR", "The compiler failed: " + e)));
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private void apply(String name, Compile compile) {
        long now = System.currentTimeMillis();
        if (compile.compiled() == null) {
            // the modules of the last good version keep running
            putResult(name, new ScriptResult(Status.ERROR, compile.diagnostics(), moduleNames(name), now));
            changed();
            return;
        }

        unload(name, true);
        loading = name;
        declared = new ArrayList<>();
        Throwable error;
        try {
            long started = System.currentTimeMillis();
            trace(name + ": running the script body");
            error = KotlinEngine.evaluate(compile.compiled());
            trace(name + ": script body done in " + (System.currentTimeMillis() - started) + " ms" + (error == null ? "" : ", threw " + error));
        } catch (Throwable t) {
            error = t;
        } finally {
            loading = null;
        }
        List<ScriptModule> modules = declared;
        declared = null;

        List<ScriptDiagnostic> diagnostics = new ArrayList<>(compile.diagnostics());
        if (error != null) {
            cleanup(name);
            diagnostics.add(locate(name, unwrap(error), ""));
            putResult(name, new ScriptResult(Status.ERROR, diagnostics, List.of(), now));
            changed();
            return;
        }

        List<ScriptModule> registered = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (ScriptModule module : modules) {
            if (Ruhtles.MODULES.register(module)) {
                if (Ruhtles.CONFIGS != null) Ruhtles.CONFIGS.attach(module);
                registered.add(module);
                names.add(module.name);
            } else {
                diagnostics.add(new ScriptDiagnostic(0, 0, "ERROR", "A module named " + module.name + " already exists"));
            }
        }
        loaded.put(name, registered);
        boolean bad = diagnostics.stream().anyMatch(d -> d.severity().equals("ERROR"));
        putResult(name, new ScriptResult(bad ? Status.ERROR : Status.OK, diagnostics, names, now));
        changed();
    }

    /** Takes the modules of a script out. With keepState their settings are remembered for the next load. */
    private void unload(String name, boolean keepState) {
        cleanup(name);
        List<ScriptModule> modules = loaded.remove(name);
        if (modules == null) return;
        for (ScriptModule module : modules) {
            if (keepState && Ruhtles.CONFIGS != null) Ruhtles.CONFIGS.detach(module);
            module.kill();
            Ruhtles.MODULES.unregister(module);
            failed.remove(module);
        }
    }


    private void watch() {
        if (!Files.isDirectory(dir)) return;
        List<String> names = names();
        for (String name : names) {
            long modified = modified(file(name));
            Long known = seen.get(name);
            if (known == null || known != modified) reload(name);
        }
        for (String name : new ArrayList<>(seen.keySet())) {
            if (!names.contains(name)) {
                seen.remove(name);
                reload(name);
            }
        }
    }

    private List<String> moduleNames(String script) {
        List<ScriptModule> modules = loaded.get(script);
        if (modules == null) return List.of();
        List<String> names = new ArrayList<>();
        for (ScriptModule module : modules) names.add(module.name);
        return names;
    }

    // ---------------------------------------------------------------- console

    public enum LogLevel { TRACE, INFO, SUCCESS, WARN, ERROR }

    /** One console line; {@code script} is null for engine messages. */
    public record LogEntry(long time, LogLevel level, @Nullable String script, String message) {
    }

    private static final int CONSOLE_SIZE = 600;
    private final java.util.ArrayDeque<LogEntry> console = new java.util.ArrayDeque<>();
    private final List<Runnable> consoleListeners = new CopyOnWriteArrayList<>();
    private volatile long consoleVersion;

    /** Adds a console line (any thread). */
    public void log(@Nullable String script, LogLevel level, String message) {
        LogEntry entry = new LogEntry(System.currentTimeMillis(), level, script, message == null ? "null" : message);
        synchronized (console) {
            console.addLast(entry);
            while (console.size() > CONSOLE_SIZE) console.removeFirst();
            consoleVersion++;
        }
        for (Runnable listener : consoleListeners) {
            try {
                listener.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public List<LogEntry> console() {
        synchronized (console) {
            return new ArrayList<>(console);
        }
    }

    public long consoleVersion() {
        return consoleVersion;
    }

    public void clearConsole() {
        synchronized (console) {
            console.clear();
            consoleVersion++;
        }
    }

    public void addConsoleListener(Runnable listener) {
        consoleListeners.add(listener);
    }

    private void putResult(String name, ScriptResult result) {
        ScriptResult previous = results.put(name, result);
        try {
            switch (result.status()) {
                case COMPILING -> log(name, LogLevel.INFO, "compiling");
                case OK -> {
                    log(name, LogLevel.SUCCESS, result.modules().isEmpty() ? "loaded, no modules" : "loaded: " + String.join(", ", result.modules()));
                    for (ScriptDiagnostic d : result.diagnostics()) log(name, LogLevel.WARN, describe(d));
                }
                case ERROR -> {
                    List<ScriptDiagnostic> before = previous == null ? List.of() : previous.diagnostics();
                    int shown = 0;
                    for (ScriptDiagnostic d : result.diagnostics()) {
                        if (before.contains(d) || shown++ >= 20) continue;
                        log(name, "ERROR".equalsIgnoreCase(d.severity()) ? LogLevel.ERROR : LogLevel.WARN, describe(d));
                    }
                }
                case NOT_LOADED -> {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String describe(ScriptDiagnostic d) {
        return (d.line() > 0 ? d.line() + ":" + d.column() + " " : "") + d.message();
    }

    private void changed() {
        onGame(() -> {
            for (Runnable listener : listeners) {
                try {
                    listener.run();
                } catch (Throwable t) {
                    LOGGER.warn("Script listener failed", t);
                }
            }
        });
    }

    /** Game-thread work: run now on the game thread, else queued and drained by our own client tick hook. */
    private void onGame(Runnable runnable) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.isSameThread()) runGuarded(runnable);
        else gameQueue.add(runnable);
    }

    private void drainGameQueue() {
        Runnable next;
        while ((next = gameQueue.poll()) != null) runGuarded(next);
    }

    private static void runGuarded(Runnable runnable) {
        try {
            runnable.run();
        } catch (Throwable t) {
            LOGGER.error("Script task failed on the game thread", t);
            trace("game-thread task failed: " + t);
        }
    }

    private final java.util.Queue<Runnable> gameQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final Map<String, Long> compileStarted = new ConcurrentHashMap<>();
    /** The first compile warms the compiler up inside Knot (about 90 s seen in dev), later ones take seconds. */
    private static final long FIRST_TIMEOUT_MS = 300_000;
    private static final long TIMEOUT_MS = 120_000;
    private volatile boolean warmed;

    private static void trace(String message) {
        try {
            dev.lib.Trace.log("scripts", message);
            INSTANCE.log(null, LogLevel.TRACE, message);
        } catch (Throwable ignored) {
            LOGGER.info("[scripts] {}", message);
        }
    }

    /** Applies a compile on the game thread; always completes the future and never leaves the script COMPILING. */
    private void finish(String name, long generation, Compile compile, CompletableFuture<ScriptResult> future) {
        try {
            if (generations.getOrDefault(name, 0L) == generation) {
                compileStarted.remove(name);
                long started = System.currentTimeMillis();
                apply(name, compile);
                trace(name + ": applied in " + (System.currentTimeMillis() - started) + " ms, " + result(name).status()
                    + ", modules " + result(name).modules());
            } else {
                trace(name + ": result of generation " + generation + " is stale, dropped");
            }
        } catch (Throwable t) {
            LOGGER.error("Could not load script {}", name, t);
            trace(name + ": load failed: " + t);
            putResult(name, new ScriptResult(Status.ERROR, List.of(new ScriptDiagnostic(0, 0, "ERROR", "Loading failed: " + t)),
                moduleNames(name), System.currentTimeMillis()));
            changed();
        } finally {
            if (result(name).status() == Status.COMPILING && generations.getOrDefault(name, 0L) == generation) {
                putResult(name, new ScriptResult(Status.ERROR, List.of(new ScriptDiagnostic(0, 0, "ERROR", "Loading did not finish")),
                    moduleNames(name), System.currentTimeMillis()));
                changed();
            }
            future.complete(result(name));
        }
    }

    private void checkTimeouts() {
        long now = System.currentTimeMillis();
        long limit = warmed ? TIMEOUT_MS : FIRST_TIMEOUT_MS;
        for (Map.Entry<String, Long> entry : compileStarted.entrySet()) {
            if (now - entry.getValue() < limit) continue;
            String name = entry.getKey();
            compileStarted.remove(name);
            generations.merge(name, 1L, Long::sum);
            trace(name + ": compiler timed out after " + (now - entry.getValue()) + " ms");
            putResult(name, new ScriptResult(Status.ERROR, List.of(new ScriptDiagnostic(0, 0, "ERROR",
                "The compiler timed out after " + (limit / 1000) + " s (see logs/latest.log)")), moduleNames(name), now));
            changed();
        }
    }

    private static ScriptDiagnostic locate(String script, Throwable error, String prefix) {
        int line = 0;
        for (StackTraceElement element : error.getStackTrace()) {
            if ((script + EXTENSION).equals(element.getFileName()) && element.getLineNumber() > 0) {
                line = element.getLineNumber();
                break;
            }
        }
        return new ScriptDiagnostic(line, 0, "ERROR", prefix + error);
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof java.lang.reflect.InvocationTargetException || current instanceof java.util.concurrent.CompletionException)
            && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static final Pattern README_VERSION = Pattern.compile("ruhtles-scripts-readme v(\\d+)");

    /** Writes the player guide as README.md when it is missing or older than the bundled one (marker on line 1). */
    private void updateReadme() throws IOException {
        String bundled;
        try (InputStream in = ScriptManager.class.getResourceAsStream("/assets/ruhtles/scripts/README.md")) {
            if (in == null) return;
            bundled = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Path target = dir.resolve("README.md");
        if (Files.isRegularFile(target)) {
            String existing = Files.readString(target, StandardCharsets.UTF_8);
            if (readmeVersion(existing) >= readmeVersion(bundled)) return;
        }
        write(target, bundled);
    }

    private static int readmeVersion(String text) {
        int end = text.indexOf('\n');
        var matcher = README_VERSION.matcher(end < 0 ? text : text.substring(0, end));
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }
    private void copyResource(String resource, Path target, boolean overwrite) throws IOException {
        if (!overwrite && Files.exists(target)) return;
        try (InputStream in = ScriptManager.class.getResourceAsStream("/assets/ruhtles/scripts/" + resource)) {
            if (in == null) return;
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static @Nullable String clean(@Nullable String name) {
        if (name == null) return null;
        String clean = stripExtension(name.strip());
        return NAME.matcher(clean).matches() && !clean.isBlank() ? clean : null;
    }

    private static String stripExtension(String name) {
        return name.endsWith(EXTENSION) ? name.substring(0, name.length() - EXTENSION.length()) : name;
    }

    private Path file(String clean) {
        return dir.resolve(clean + EXTENSION);
    }

    private void write(Path file, String text) throws IOException {
        Files.createDirectories(dir);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis() ^ Files.size(file) * 31;
        } catch (IOException e) {
            return -1;
        }
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(text.hashCode()) + ":" + text.length();
        }
    }

}
