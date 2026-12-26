package dev.features.recorder;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.boot.Ruhtles;
import dev.ui.kit.Lang;
import dev.ui.hud.Notifications;
import dev.features.recorder.RecorderModule;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

public final class Recorder {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Recorder INSTANCE = new Recorder();
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
    private static final String TITLE = "Recorder";

    public static volatile @Nullable Consumer<AudioSink> audioStart;
    public static volatile @Nullable Runnable audioStop;

    private @Nullable Capture capture;
    private boolean audioHooked;

    private volatile @Nullable Session session;
    private volatile @Nullable Session last;
    private volatile @Nullable Path lastFile;
    private volatile @Nullable String error;

    private Recorder() {
    }

    public static Recorder get() {
        return INSTANCE;
    }

    public static void onFrame(RenderTarget target) {
        Capture c = INSTANCE.capture;
        if (c != null) INSTANCE.frame(c, target);
    }

    private void frame(Capture c, RenderTarget target) {
        if (c.session.failed) {
            failStop(c.session.error);
            return;
        }
        try {
            c.frame(target);
        } catch (RuntimeException e) {
            LOGGER.warn("Recorder frame capture failed", e);
            failStop(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    public boolean recording() {
        return session != null;
    }

    public void start() {
        if (!RenderSystem.isOnRenderThread()) {
            Minecraft.getInstance().execute(this::start);
            return;
        }
        if (capture != null) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget target = mc.gameRenderer.mainRenderTarget();
        if (target.getColorTexture() == null) {
            reportError(Lang.tr("The frame is not ready yet"));
            return;
        }

        float scale = scale();
        int width = Math.max(16, Math.round(target.width * scale) & ~1);
        int height = Math.max(16, Math.round(target.height * scale) & ~1);
        boolean withAudio = audio() && audioStart != null;

        Session s;
        Capture c;
        try {
            s = new Session(this, newFile(), width, height, fps(), quality(), withAudio);
        } catch (RuntimeException | OutOfMemoryError e) {
            LOGGER.warn("Recorder could not start", e);
            reportError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return;
        }
        try {
            c = new Capture(s);
        } catch (RuntimeException e) {
            for (Frame frame : s.frames) frame.free();
            LOGGER.warn("Recorder could not start", e);
            reportError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            return;
        }

        error = null;
        capture = c;
        session = s;
        last = s;
        s.begin();

        Consumer<AudioSink> hook = audioStart;
        PcmBuffer pcm = s.audio;
        if (hook != null && pcm != null) {
            try {
                hook.accept(pcm);
                audioHooked = true;
            } catch (RuntimeException e) {
                LOGGER.warn("Recorder sound capture did not start", e);
            }
        }

        syncModule(true);
        Notifications.push(TITLE, Lang.tr("Recording started"), Notifications.Kind.INFO, null);
    }

    public void stop() {
        if (!RenderSystem.isOnRenderThread()) {
            Minecraft.getInstance().execute(this::stop);
            return;
        }
        Capture c = capture;
        if (c == null) return;
        capture = null;
        session = null;
        if (audioHooked) {
            audioHooked = false;
            Runnable hook = audioStop;
            if (hook != null) {
                try {
                    hook.run();
                } catch (RuntimeException e) {
                    LOGGER.warn("Recorder sound capture did not stop", e);
                }
            }
        }
        c.session.requestStop(c.nextTicket(), c.currentIndex());
        try {
            c.close();
        } catch (RuntimeException e) {
            LOGGER.warn("Recorder buffers did not close", e);
        }
        syncModule(false);
    }

    private void failStop(@Nullable String message) {
        stop();
        reportError(message);
    }

    private void reportError(@Nullable String message) {
        String text = message == null ? Lang.tr("Recording failed") : message;
        error = text;
        Minecraft.getInstance().schedule(() -> syncModule(false));
        Notifications.push(TITLE, text, Notifications.Kind.ERROR, null);
    }

    void sessionDone(Session s) {
        Minecraft.getInstance().execute(() -> {
            if (s.failed) {
                LOGGER.warn("Recording failed: {}", s.error);
                if (!java.util.Objects.equals(s.error, error)) reportError(s.error);
                if (s.written > 0) lastFile = s.file;
                return;
            }
            if (s.written == 0) return;
            lastFile = s.file;
            Notifications.push(TITLE, Lang.format("Saved %s", s.file.getFileName().toString()), Notifications.Kind.INFO, null);
        });
    }

    public boolean finishing() {
        Session s = last;
        return s != null && s.stopRequested && !s.complete;
    }

    public float seconds() {
        Session s = session;
        if (s != null) return (System.nanoTime() - s.startNs) / 1.0E9F;
        s = last;
        return s == null ? 0.0F : s.written / (float) s.fps;
    }

    public int frames() {
        Session s = last;
        return s == null ? 0 : (int) s.written;
    }

    public int dropped() {
        Session s = last;
        return s == null ? 0 : (int) s.repeats;
    }

    public long bytes() {
        Session s = last;
        return s == null ? 0L : s.bytes;
    }

    public float load() {
        Session s = session;
        return s == null ? 0.0F : Math.clamp(s.load(), 0.0F, 1.0F);
    }

    public @Nullable Path lastFile() {
        return lastFile;
    }

    public Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("recordings");
    }

    public @Nullable String error() {
        return error;
    }

    public @Nullable AudioSink audioSink() {
        Session s = session;
        return s == null ? null : s.audio;
    }

    public int fps() {
        RecorderModule module = module();
        return module != null && module.fps.is("60") ? 60 : 30;
    }

    public float scale() {
        RecorderModule module = module();
        if (module == null) return 0.75F;
        if (module.scale.is("100%")) return 1.0F;
        if (module.scale.is("50%")) return 0.5F;
        return 0.75F;
    }

    public int quality() {
        RecorderModule module = module();
        return module == null ? 80 : Math.clamp(module.quality.getInt(), 1, 100);
    }

    public boolean audio() {
        RecorderModule module = module();
        return module == null || module.gameSound.isEnabled();
    }

    private static @Nullable RecorderModule module() {
        if (Ruhtles.MODULES == null) return null;
        try {
            return Ruhtles.MODULES.get(RecorderModule.class);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void syncModule(boolean on) {
        RecorderModule module = module();
        if (module != null && module.isEnabled() != on) module.setEnabled(on);
    }

    private Path newFile() {
        Path dir = folder();
        String base = "Recording " + LocalDateTime.now().format(NAME);
        Path file = dir.resolve(base + ".avi");
        for (int i = 2; Files.exists(file); i++) file = dir.resolve(base + " (" + i + ").avi");
        return file;
    }
}
