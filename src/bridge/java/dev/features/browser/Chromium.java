package dev.features.browser;

import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.EnumProgress;
import me.friwi.jcefmaven.UnsupportedPlatformException;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefContextMenuParams;
import org.cef.callback.CefJSDialogCallback;
import org.cef.callback.CefMenuModel;
import org.cef.handler.CefContextMenuHandlerAdapter;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefJSDialogHandler;
import org.cef.handler.CefJSDialogHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.misc.BoolRef;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public final class Chromium {
    private static final Logger LOGGER = LoggerFactory.getLogger("ruhtles/browser");

    public enum Stage { IDLE, LOCATING, DOWNLOADING, EXTRACTING, INSTALLING, INITIALIZING, READY, FAILED }

    private static volatile Stage stage = Stage.IDLE;
    private static volatile float progress = -1;
    private static volatile @Nullable String error;
    private static volatile @Nullable CefApp app;
    private static volatile @Nullable CefClient client;
    private static boolean hooked;
    static final boolean MAC = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac");
    private static final List<WebView> VIEWS = new CopyOnWriteArrayList<>();

    private Chromium() {
    }

    public static Stage stage() {
        return stage;
    }

    public static float progress() {
        return progress;
    }

    public static @Nullable String error() {
        return error;
    }

    public static boolean ready() {
        return stage == Stage.READY && client != null;
    }

    static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("ruhtles");
    }

    public static synchronized void start() {
        if (stage != Stage.IDLE && stage != Stage.FAILED) return;
        if (!hooked) {
            hooked = true;
            ClientLifecycleEvents.CLIENT_STOPPING.register(c -> shutdown());
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(c -> {
                if (VIEWS.isEmpty()) return;
                long now = System.currentTimeMillis();
                for (WebView view : VIEWS) view.hideIfStale(now);
            });
        }
        error = null;
        progress = -1;
        stage = Stage.LOCATING;
        dev.lib.Trace.log("browser", "start, " + System.getProperty("os.name") + " " + System.getProperty("os.arch") + ", folder " + folder().resolve("jcef"));
        Thread thread = new Thread(Chromium::boot, "Ruhtles Chromium");
        thread.setDaemon(true);
        thread.start();
    }

    private static void boot() {
        try {
            CefAppBuilder builder = new CefAppBuilder();
            File install = folder().resolve("jcef").toFile();
            builder.setInstallDir(install);
            builder.setProgressHandler(Chromium::progress);
            builder.addJcefArgs(
                "--autoplay-policy=no-user-gesture-required",
                "--disable-gpu-vsync",
                "--enable-smooth-scrolling",
                "--disable-features=CalculateNativeWinOcclusion,MediaRouter,DialMediaRouteProvider,Translate,"
                    + "OptimizationHints,OptimizationGuideModelDownloading,SpareRendererForSitePerProcess,"
                    + "InterestFeedContentSuggestions,PrivacySandboxSettings4",
                "--disable-component-update",
                "--disable-background-networking",
                "--disable-domain-reliability",
                "--disable-breakpad",
                "--metrics-recording-only",
                "--no-pings",
                "--no-first-run",
                "--no-default-browser-check",
                "--process-per-site",
                "--enable-accelerated-video-decode"
            );
            if (MAC) {
                builder.addJcefArgs("--use-mock-keychain");
            }
            CefSettings settings = builder.getCefSettings();
            settings.windowless_rendering_enabled = true;
            File cache = folder().resolve("jcef-cache").toFile();
            settings.root_cache_path = cache.getAbsolutePath();
            settings.cache_path = cache.getAbsolutePath();
            settings.persist_session_cookies = true;
            settings.log_file = folder().resolve("jcef-cache").resolve("chromium.log").toString();
            settings.log_severity = Boolean.getBoolean("ruhtles.browser.verbose")
                ? CefSettings.LogSeverity.LOGSEVERITY_INFO : CefSettings.LogSeverity.LOGSEVERITY_WARNING;
            settings.background_color = settings.new ColorType(255, 255, 255, 255);

            dev.lib.Trace.log("browser", "args " + builder.getJcefArgs() + ", cache " + cache);
            CefApp built = MAC ? bootMac(builder, install, settings) : builder.build();
            dev.lib.Trace.log("browser", "CEF built, state " + CefApp.getState() + ", creating the client");
            stage = Stage.INITIALIZING;
            CefClient created = built.createClient();
            dev.lib.Trace.log("browser", "client created, state " + CefApp.getState());
            installHandlers(created);
            app = built;
            client = created;
            if (CefApp.getState() == CefApp.CefAppState.INITIALIZATION_FAILED) throw new IllegalStateException("Chromium did not start");
            progress = 1;
            stage = Stage.READY;
            LOGGER.info("Chromium {} is ready", built.getVersion());
        } catch (UnsupportedPlatformException e) {
            fail("Chromium is not available for this system", e);
        } catch (Throwable e) {
            boolean network = e instanceof java.io.IOException;
            fail(network ? "Could not download Chromium, check the connection" : "Chromium could not start", e);
        }
    }

    private static CefApp bootMac(CefAppBuilder builder, File install, CefSettings settings) throws Exception {
        builder.install();
        String dir = install.getAbsolutePath();
        String helper = dir + "/jcef Helper.app/Contents/MacOS/jcef Helper";
        List<String> args = new java.util.ArrayList<>(builder.getJcefArgs());
        args.add(0, "--framework-dir-path=" + dir + "/Chromium Embedded Framework.framework");
        args.add(0, "--main-bundle-path=" + dir + "/jcef Helper.app");
        args.add(0, "--browser-subprocess-path=" + helper);
        String[] array = args.toArray(new String[0]);
        String path = System.getProperty("java.library.path", "");
        if (!path.contains(dir)) System.setProperty("java.library.path", path.isEmpty() ? dir : path + File.pathSeparator + dir);
        org.cef.SystemBootstrap.setLoader(name -> System.load(dir + "/lib" + name + ".dylib"));
        stage = Stage.INITIALIZING;
        dev.lib.Trace.log("browser", "macOS: loading the libraries on the main thread");
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            forceHeadless();
            java.awt.Toolkit.getDefaultToolkit();
            System.load(dir + "/libjcef.dylib");
            if (!CefApp.startup(array)) throw new IllegalStateException("the Chromium framework did not load");
        }, Minecraft.getInstance()).get(30, java.util.concurrent.TimeUnit.SECONDS);
        settings.browser_subprocess_path = helper;
        return CefApp.getInstance(array, settings);
    }

    @SuppressWarnings({"removal", "deprecation"})
    private static void forceHeadless() {
        if (java.awt.GraphicsEnvironment.isHeadless()) return;
        try {
            java.lang.reflect.Field theUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);
            java.lang.reflect.Field field = java.awt.GraphicsEnvironment.class.getDeclaredField("headless");
            unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), Boolean.TRUE);
        } catch (Throwable e) {
            LOGGER.warn("Browser: could not switch AWT to headless", e);
        }
        if (!java.awt.GraphicsEnvironment.isHeadless()) throw new IllegalStateException("AWT is not headless, Chromium would freeze the game");
    }

    private static void fail(String message, Throwable e) {
        dev.lib.Trace.error("browser", "boot failed: " + message, e);
        error = message;
        stage = Stage.FAILED;
    }

    private static void progress(EnumProgress state, float percent) {
        if (stageOf(state) != stage) dev.lib.Trace.log("browser", "stage " + state + (percent >= 0 ? " " + Math.round(percent) + "%" : ""));
        stage = switch (state) {
            case LOCATING -> Stage.LOCATING;
            case DOWNLOADING -> Stage.DOWNLOADING;
            case EXTRACTING -> Stage.EXTRACTING;
            case INSTALL -> Stage.INSTALLING;
            case INITIALIZING, INITIALIZED -> Stage.INITIALIZING;
        };
        progress = percent < 0 ? -1 : Math.clamp(percent / 100f, 0, 1);
    }

    private static Stage stageOf(EnumProgress state) {
        return switch (state) {
            case LOCATING -> Stage.LOCATING;
            case DOWNLOADING -> Stage.DOWNLOADING;
            case EXTRACTING -> Stage.EXTRACTING;
            case INSTALL -> Stage.INSTALLING;
            case INITIALIZING, INITIALIZED -> Stage.INITIALIZING;
        };
    }

    static @Nullable CefClient client() {
        return client;
    }

    static void add(WebView view) {
        VIEWS.add(view);
    }

    static void remove(WebView view) {
        VIEWS.remove(view);
    }

    private static void forView(CefBrowser browser, Consumer<WebView> action) {
        for (WebView view : VIEWS) {
            if (view.browser() == browser) {
                action.accept(view);
                return;
            }
        }
    }

    private static void installHandlers(CefClient client) {
        client.addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override
            public void onAddressChange(CefBrowser browser, CefFrame frame, String url) {
                if (frame == null || frame.isMain()) forView(browser, v -> v.onAddress(url));
            }

            @Override
            public void onTitleChange(CefBrowser browser, String title) {
                forView(browser, v -> v.onTitle(title));
            }

            @Override
            public boolean onCursorChange(CefBrowser browser, int cursorType) {
                return true;
            }

        });
        client.addLoadHandler(new CefLoadHandlerAdapter() {
            @Override
            public void onLoadingStateChange(CefBrowser browser, boolean isLoading, boolean canGoBack, boolean canGoForward) {
                forView(browser, v -> v.onLoading(isLoading, canGoBack, canGoForward));
            }

            @Override
            public void onLoadError(CefBrowser browser, CefFrame frame, CefLoadHandler.ErrorCode errorCode, String errorText, String failedUrl) {
                dev.lib.Trace.warn("browser", "load error " + errorCode + " " + errorText + " for " + failedUrl);
                if (errorCode == CefLoadHandler.ErrorCode.ERR_ABORTED || (frame != null && !frame.isMain())) return;
                forView(browser, v -> v.onError(errorCode.name(), failedUrl));
            }
        });
        client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
            @Override
            public boolean onBeforePopup(CefBrowser browser, CefFrame frame, String targetUrl, String targetFrameName) {
                forView(browser, v -> Minecraft.getInstance().execute(() -> v.onPopup(targetUrl)));
                return true;
            }
        });
        client.addRequestHandler(new org.cef.handler.CefRequestHandlerAdapter() {
            @Override
            public void onRenderProcessTerminated(CefBrowser browser, org.cef.handler.CefRequestHandler.TerminationStatus status, int errorCode, String errorString) {
                dev.lib.Trace.warn("browser", "render process terminated: " + status + " code " + errorCode + " " + errorString + " at " + browser.getURL());
            }
        });
        client.addContextMenuHandler(new CefContextMenuHandlerAdapter() {
            @Override
            public void onBeforeContextMenu(CefBrowser browser, CefFrame frame, CefContextMenuParams params, CefMenuModel model) {
                model.clear();
            }
        });
        client.addJSDialogHandler(new CefJSDialogHandlerAdapter() {
            @Override
            public boolean onJSDialog(CefBrowser browser, String originUrl, CefJSDialogHandler.JSDialogType dialogType, String messageText, String defaultPromptText,
                                      CefJSDialogCallback callback, BoolRef suppressMessage) {
                suppressMessage.set(true);
                return false;
            }

            @Override
            public boolean onBeforeUnloadDialog(CefBrowser browser, String messageText, boolean isReload, CefJSDialogCallback callback) {
                callback.Continue(true, "");
                return true;
            }
        });
    }

    public static void shutdown() {
        CefApp current = app;
        if (current == null) return;
        dev.lib.Trace.log("browser", "shutdown, " + VIEWS.size() + " pages open");
        try {
            for (WebView view : VIEWS) view.closeBrowser();
            CefClient c = client;
            if (c != null) c.dispose();
            current.dispose();
            long until = System.currentTimeMillis() + 1500;
            while (CefApp.getState() != CefApp.CefAppState.TERMINATED && System.currentTimeMillis() < until) {
                if (MAC && Minecraft.getInstance().isSameThread()) org.lwjgl.sdl.SDLEvents.SDL_PumpEvents();
                Thread.sleep(MAC ? 5 : 20);
            }
        } catch (Throwable e) {
            dev.lib.Trace.error("browser", "Chromium did not shut down cleanly", e);
        }
        dev.lib.Trace.log("browser", "shutdown done, state " + CefApp.getState());
        app = null;
        client = null;
        stage = Stage.IDLE;
    }
}
