package dev.features.music;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.boot.Ruhtles;
import dev.features.music.MusicLibrary.Track;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MusicTaste {
    private static final Gson GSON = new GsonBuilder().create();
    private static final long HOUR = 3_600_000L;
    private static MusicTaste instance;

    public static final class TrackStat {
        public long lastPlayed;
        public int finishes;
        public int skips;
        public long lastSkipped;
    }

    public static final class ArtistStat {
        public double score;
        public int plays;
    }

    public List<Track> yandexLikes = new ArrayList<>();
    public long yandexImported;
    public Map<String, TrackStat> tracks = new HashMap<>();
    public Map<String, ArtistStat> artists = new HashMap<>();

    private transient @Nullable Map<String, Double> affinityCache;
    private transient @Nullable List<Track> likesCache;
    private transient volatile long saveStamp;

    public static synchronized MusicTaste get() {
        if (instance == null) {
            instance = new MusicTaste();
            try {
                if (Files.exists(file())) {
                    MusicTaste read = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), MusicTaste.class);
                    if (read != null) instance = read;
                }
            } catch (Exception e) {
                MusicLibrary.LOGGER.warn("Could not read the music taste", e);
            }
            if (instance.tracks == null) instance.tracks = new HashMap<>();
            if (instance.artists == null) instance.artists = new HashMap<>();
        }
        return instance;
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve(Ruhtles.MOD_ID).resolve("music_taste.json");
    }

    private synchronized void saveNow() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (Exception e) {
            MusicLibrary.LOGGER.warn("Could not save the music taste", e);
        }
    }

    public void save() {
        long stamp = ++saveStamp;
        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                return;
            }
            if (stamp == saveStamp) saveNow();
        }, "ruhtles music taste");
        thread.setDaemon(true);
        thread.start();
    }

    public static String mainArtist(String artist) {
        String lower = artist.toLowerCase(Locale.ROOT);
        for (String split : new String[] { ",", " feat", " ft.", " & ", " x ", " and ", " и " }) {
            int at = lower.indexOf(split);
            if (at > 0) lower = lower.substring(0, at);
        }
        return lower.trim();
    }

    public static String songKey(Track track) {
        return normalize(mainArtist(track.artist())) + "|" + normalize(track.title());
    }

    public static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        lower = lower.replaceAll("[(\\[][^)\\]]*[)\\]]", " ");
        lower = lower.replaceAll(" - .*(remaster|version|edit|mix|live).*$", " ");
        return lower.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    public synchronized List<Track> allLikes() {
        if (likesCache != null) return likesCache;
        Map<String, Track> unique = new LinkedHashMap<>();
        for (Track track : MusicLibrary.get().favorites()) unique.putIfAbsent(songKey(track), track);
        for (Track track : yandexLikes) unique.putIfAbsent(songKey(track), track);
        likesCache = List.copyOf(unique.values());
        return likesCache;
    }

    public synchronized void importedYandex(List<Track> likes) {
        yandexLikes = new ArrayList<>(likes);
        yandexImported = System.currentTimeMillis();
        affinityCache = null;
        likesCache = null;
        save();
    }

    public synchronized void started(Track track) {
        stat(track).lastPlayed = System.currentTimeMillis();
        artist(track).plays++;
        save();
    }

    public synchronized void finished(Track track) {
        stat(track).finishes++;
        artist(track).score += 0.6;
        affinityCache = null;
        likesCache = null;
        save();
    }

    public synchronized void skipped(Track track, long positionMs) {
        if (positionMs > 0 && track.durationMs() > 0 && positionMs > track.durationMs() * 0.8) {
            finished(track);
            return;
        }
        TrackStat stat = stat(track);
        stat.skips++;
        stat.lastSkipped = System.currentTimeMillis();
        artist(track).score -= positionMs < 30_000 ? 1 : 0.3;
        affinityCache = null;
        likesCache = null;
        save();
    }

    public synchronized void liked(Track track, boolean liked) {
        artist(track).score += liked ? 2 : -2;
        affinityCache = null;
        likesCache = null;
        save();
    }

    private TrackStat stat(Track track) {
        return tracks.computeIfAbsent(songKey(track), k -> new TrackStat());
    }

    private ArtistStat artist(Track track) {
        return artists.computeIfAbsent(mainArtist(track.artist()), k -> new ArtistStat());
    }

    public synchronized double affinity(String artist) {
        return affinities().getOrDefault(mainArtist(artist), 0.0);
    }

    private Map<String, Double> affinities() {
        if (affinityCache != null) return affinityCache;
        Map<String, Double> map = new HashMap<>();
        for (Track track : allLikes()) map.merge(mainArtist(track.artist()), 1.0, Double::sum);
        artists.forEach((name, stat) -> map.merge(name, stat.score, Double::sum));
        affinityCache = map;
        return map;
    }

    public synchronized List<String> topArtists(int count) {
        return affinities().entrySet().stream().filter(e -> e.getValue() > 0).sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(count).map(Map.Entry::getKey).toList();
    }

    public synchronized double penalty(Track track) {
        TrackStat stat = tracks.get(songKey(track));
        if (stat == null) return 0;
        long now = System.currentTimeMillis();
        double penalty = 0;
        long sincePlayed = now - stat.lastPlayed;
        if (sincePlayed < 6 * HOUR) penalty += 4;
        else if (sincePlayed < 72 * HOUR) penalty += 1.2;
        if (stat.lastSkipped > 0 && now - stat.lastSkipped < 14 * 24 * HOUR) penalty += 3;
        penalty += Math.max(0, stat.skips - stat.finishes) * 0.8;
        return penalty;
    }

    public synchronized boolean unknown(String artist) {
        String name = mainArtist(artist);
        return !affinities().containsKey(name) && !artists.containsKey(name);
    }

    public synchronized List<Track> seeds(int count, java.util.Random random) {
        List<Track> likes = allLikes();
        if (likes.isEmpty()) return List.of();
        Map<String, Double> affinity = affinities();
        List<Track> sorted = new ArrayList<>(likes);
        sorted.sort(Comparator.comparingDouble(t -> -(affinity.getOrDefault(mainArtist(t.artist()), 0.0) + random.nextDouble() * 3)));
        return sorted.subList(0, Math.min(count, sorted.size()));
    }
}
