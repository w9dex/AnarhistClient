package dev.features.music;

import dev.features.music.MusicLibrary.Track;
import dev.features.music.source.YandexMusic;
import org.jspecify.annotations.Nullable;

import java.util.List;

public final class MusicImport {
    private static final long AGAIN = 12 * 3_600_000L;
    private static volatile boolean busy;
    private static volatile int progress;
    private static volatile @Nullable String result;
    private static volatile boolean failed;

    private MusicImport() {
    }

    public static boolean busy() {
        return busy;
    }

    public static int progress() {
        return progress;
    }

    public static @Nullable String takeResult() {
        String text = result;
        result = null;
        return text;
    }

    public static boolean failed() {
        return failed;
    }

    public static void yandexIfStale() {
        if (busy || !YandexMusic.get().available()) return;
        if (System.currentTimeMillis() - MusicTaste.get().yandexImported < AGAIN) return;
        yandex();
    }

    public static synchronized boolean yandex() {
        if (busy || !YandexMusic.get().available()) return false;
        busy = true;
        progress = 0;
        failed = false;
        Thread thread = new Thread(() -> {
            try {
                dev.lib.Trace.log("music", "import of the Yandex likes starts");
                List<Track> likes = YandexMusic.get().likes(count -> progress = count);
                MusicTaste.get().importedYandex(likes);
                dev.lib.Trace.log("music", "import done: " + likes.size() + " likes");
                result = dev.ui.kit.Lang.format("%d likes from Yandex Music", likes.size());
            } catch (Exception e) {
                dev.lib.Trace.error("music", "the import failed", e);
                failed = true;
                result = dev.ui.kit.Lang.tr("The import failed") + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                busy = false;
            }
        }, "ruhtles music import");
        thread.setDaemon(true);
        thread.start();
        return true;
    }
}
