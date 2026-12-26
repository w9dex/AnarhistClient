package dev.features.music;

import dev.features.music.MusicLibrary.Track;
import dev.features.music.source.SoundCloud;
import dev.features.music.source.YandexMusic;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MusicSearch {
    private static final MusicSearch INSTANCE = new MusicSearch();

    private final ExecutorService worker = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "ruhtles music search");
        thread.setDaemon(true);
        return thread;
    });
    private volatile List<Track> results = List.of();
    private volatile String query = "";
    private volatile boolean busy;
    private volatile @Nullable String error;
    private volatile int version;

    public static MusicSearch get() {
        return INSTANCE;
    }

    private MusicSearch() {
    }

    public List<Track> results() {
        return results;
    }

    public String query() {
        return query;
    }

    public boolean busy() {
        return busy;
    }

    public @Nullable String error() {
        return error;
    }

    public int version() {
        return version;
    }

    public void search(String text) {
        String wanted = text.trim();
        if (wanted.equalsIgnoreCase(query) && (busy || !results.isEmpty())) return;
        query = wanted;
        int run = ++version;
        if (wanted.isEmpty()) {
            results = List.of();
            busy = false;
            error = null;
            return;
        }
        busy = true;
        error = null;
        CompletableFuture<List<Track>> yandex = YandexMusic.get().available()
            ? CompletableFuture.supplyAsync(() -> ask(true, wanted), worker) : CompletableFuture.completedFuture(List.of());
        CompletableFuture<List<Track>> soundcloud = CompletableFuture.supplyAsync(() -> ask(false, wanted), worker);
        yandex.thenCombine(soundcloud, MusicSearch::deal).whenComplete((found, failure) -> {
            if (run != version) return;
            results = found == null ? List.of() : found;
            if (failure != null) error = failure.getMessage();
            busy = false;
            version++;
        });
    }

    private List<Track> ask(boolean yandex, String text) {
        try {
            return yandex ? YandexMusic.get().search(text) : SoundCloud.get().search(text);
        } catch (Exception e) {
            dev.lib.Trace.error("music", "search on " + (yandex ? "Yandex" : "SoundCloud") + " failed for \"" + text + "\"", e);
            String message = e.getMessage();
            error = message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
            return List.of();
        }
    }

    private static List<Track> deal(List<Track> yandex, List<Track> soundcloud) {
        List<Track> dealt = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Iterator<Track> a = yandex.iterator();
        Iterator<Track> b = soundcloud.iterator();
        while (a.hasNext() || b.hasNext()) {
            if (a.hasNext()) add(dealt, seen, a.next());
            if (b.hasNext()) add(dealt, seen, b.next());
        }
        return dealt.size() > 60 ? List.copyOf(dealt.subList(0, 60)) : List.copyOf(dealt);
    }

    private static void add(List<Track> dealt, Set<String> seen, Track track) {
        String same = (track.artist() + " - " + track.title()).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "");
        if (seen.add(same)) dealt.add(track);
    }
}
