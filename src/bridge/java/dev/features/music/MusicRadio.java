package dev.features.music;

import dev.features.music.MusicLibrary.Track;
import dev.features.music.source.SoundCloud;
import dev.features.music.source.YandexMusic;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

public final class MusicRadio {
    private static final int BATCH = 12;
    private static final Map<String, Track> RESOLVED = new ConcurrentHashMap<>();

    private enum Origin {
        LIKE(1.0), SIMILAR(1.25), WAVE(1.1), TRENDING(0.5);

        final double weight;

        Origin(double weight) {
            this.weight = weight;
        }
    }

    private record Candidate(Track track, Origin origin, double score) {
    }

    private MusicRadio() {
    }

    public static List<Track> forYou(@Nullable Track seed) throws IOException {
        return batch(seed, false);
    }

    public static List<Track> discover(@Nullable Track seed) throws IOException {
        return batch(seed, true);
    }

    private static List<Track> batch(@Nullable Track seed, boolean discover) throws IOException {
        Random random = new Random();
        MusicTaste taste = MusicTaste.get();
        Map<String, Candidate> candidates = new LinkedHashMap<>();
        IOException failure = null;

        if (!discover) {
            List<Track> likes = new ArrayList<>(taste.allLikes());
            java.util.Collections.shuffle(likes, random);
            for (Track track : likes.subList(0, Math.min(40, likes.size()))) add(candidates, track, Origin.LIKE, taste, random, false);
        }

        List<Track> seeds = new ArrayList<>();
        if (seed != null) seeds.add(seed);
        seeds.addAll(taste.seeds(discover ? 4 : 3, random));
        int lookups = 0;
        for (Track one : seeds) {
            if (lookups >= (discover ? 4 : 3)) break;
            try {
                List<Track> similar = similar(one);
                lookups++;
                for (Track track : similar) add(candidates, track, Origin.SIMILAR, taste, random, discover);
            } catch (IOException e) {
                failure = e;
            }
        }

        if (YandexMusic.get().available()) {
            try {
                for (Track track : YandexMusic.get().wave(seed != null && YandexMusic.ID.equals(seed.source()) ? seed : null)) {
                    add(candidates, track, Origin.WAVE, taste, random, discover);
                }
            } catch (IOException e) {
                failure = e;
            }
        }

        if (candidates.size() < BATCH) {
            try {
                for (Track track : SoundCloud.get().trending()) add(candidates, track, Origin.TRENDING, taste, random, discover);
            } catch (IOException e) {
                failure = e;
            }
        }
        if (candidates.isEmpty() && failure != null) throw failure;
        return pick(new ArrayList<>(candidates.values()));
    }

    private static void add(Map<String, Candidate> candidates, Track track, Origin origin, MusicTaste taste, Random random, boolean discover) {
        String key = MusicTaste.songKey(track);
        if (candidates.containsKey(key)) return;
        double affinity = taste.affinity(track.artist());
        if (affinity < -3) return;
        boolean unknown = taste.unknown(track.artist());
        if (discover && !unknown) return;
        double score = origin.weight
                + 0.4 * Math.log1p(Math.max(affinity, 0))
                - 0.8 * Math.max(-affinity, 0)
                - taste.penalty(track)
                + (unknown ? 0.15 : 0)
                + random.nextDouble() * 0.6;
        candidates.put(key, new Candidate(track, origin, score));
    }

    private static List<Track> pick(List<Candidate> candidates) {
        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed());
        List<Track> batch = new ArrayList<>();
        Map<String, Integer> perArtist = new HashMap<>();
        String last = "";
        List<Candidate> left = new ArrayList<>(candidates);
        while (batch.size() < BATCH && !left.isEmpty()) {
            Candidate chosen = null;
            for (Candidate candidate : left) {
                String artist = MusicTaste.mainArtist(candidate.track().artist());
                if (artist.equals(last) || perArtist.getOrDefault(artist, 0) >= 2) continue;
                chosen = candidate;
                break;
            }
            if (chosen == null) break;
            left.remove(chosen);
            String artist = MusicTaste.mainArtist(chosen.track().artist());
            perArtist.merge(artist, 1, Integer::sum);
            last = artist;
            batch.add(chosen.track());
        }
        return batch;
    }

    private static List<Track> similar(Track seed) throws IOException {
        if (SoundCloud.ID.equals(seed.source())) return SoundCloud.get().related(seed);
        if (YandexMusic.get().available()) {
            Track yandex = YandexMusic.ID.equals(seed.source()) ? seed : resolve(seed, YandexMusic.get());
            if (yandex != null) return YandexMusic.get().similar(yandex);
        }
        Track soundcloud = resolve(seed, SoundCloud.get());
        return soundcloud == null ? List.of() : SoundCloud.get().related(soundcloud);
    }

    public static @Nullable Track resolve(Track wanted, dev.features.music.source.MusicSource source) throws IOException {
        String key = source.id() + "|" + MusicTaste.songKey(wanted);
        Track cached = RESOLVED.get(key);
        if (cached != null) return cached;
        List<Track> found = source.search(MusicTaste.mainArtist(wanted.artist()) + " " + wanted.title());
        Track best = null;
        int bestScore = 0;
        for (Track track : found) {
            int score = match(wanted, track);
            if (score > bestScore) {
                best = track;
                bestScore = score;
            }
        }
        if (best != null) RESOLVED.put(key, best);
        return best;
    }

    static int match(Track wanted, Track found) {
        String title = MusicTaste.normalize(wanted.title());
        String foundTitle = MusicTaste.normalize(found.title());
        String artist = MusicTaste.normalize(MusicTaste.mainArtist(wanted.artist()));
        String foundArtist = MusicTaste.normalize(found.artist());
        if (title.isEmpty() || foundTitle.isEmpty()) return 0;
        int score;
        if (title.equals(foundTitle)) score = 4;
        else if (foundTitle.contains(title) || title.contains(foundTitle)) score = 2;
        else return 0;
        if (!artist.isEmpty()) {
            if (foundArtist.contains(artist) || artist.contains(foundArtist) && !foundArtist.isEmpty()) score += 3;
            else if (!foundTitle.contains(artist)) return 0;
        }
        if (wanted.durationMs() > 0 && found.durationMs() > 0 && Math.abs(wanted.durationMs() - found.durationMs()) < 6000) score += 1;
        return score;
    }
}
