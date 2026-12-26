package dev.features.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Lyrics {
    public enum State { IDLE, LOADING, SYNCED, PLAIN, MISSING }

    public record Line(long startMs, String text) {
    }

    public record Song(State state, List<Line> lines) {
        static final Song LOADING = new Song(State.LOADING, List.of());
        static final Song MISSING = new Song(State.MISSING, List.of());
        static final Song IDLE = new Song(State.IDLE, List.of());
    }

    public static final long LEAD_MS = 200;
    private static final long MS_PER_LETTER = 58;

    private static final Lyrics INSTANCE = new Lyrics();
    private static final String API = "https://lrclib.net/api/";
    private static final String AGENT = "ruhtles-music";
    private static final int CACHE_SIZE = 40;
    private static final long DURATION_SLACK_MS = 8000;
    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern NOISE = Pattern.compile(
        "\\s*[(\\[](?:feat|ft|prod|with|remaster|remastered|live|explicit|official|lyrics|audio|video|mono|stereo|radio edit|bonus)[^)\\]]*[)\\]]",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern TAIL = Pattern.compile("\\s+-\\s+(?:\\d{4}\\s+)?(?:remaster|remastered|live|radio edit|single version|mono|stereo).*$",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern FEAT = Pattern.compile("\\s+(?:feat\\.?|ft\\.?|featuring)\\s+.*$", Pattern.CASE_INSENSITIVE);

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ruhtles lyrics");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, Song> cache = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Song> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    public static Lyrics get() {
        return INSTANCE;
    }

    private Lyrics() {
    }

    public synchronized Song song(MediaSession.@Nullable Track track) {
        if (track == null || track.title().isBlank()) return Song.IDLE;
        String key = key(track);
        Song known = cache.get(key);
        if (known != null) return known;
        cache.put(key, Song.LOADING);
        String artist = track.artist();
        String title = track.title();
        long duration = track.durationMs();
        worker.execute(() -> {
            Song found = find(artist, title, duration);
            synchronized (this) {
                cache.put(key, found);
            }
        });
        return Song.LOADING;
    }

    public static int lineAt(Song song, long positionMs) {
        if (song.state() != State.SYNCED) return -1;
        List<Line> lines = song.lines();
        int found = -1;
        for (int i = 0; i < lines.size() && lines.get(i).startMs() <= positionMs; i++) found = i;
        return found;
    }

    public static float sung(Song song, int index, long positionMs) {
        List<Line> lines = song.lines();
        if (index < 0 || index >= lines.size()) return 0;
        long start = lines.get(index).startMs();
        long gap = index + 1 < lines.size() ? lines.get(index + 1).startMs() - start : 5000;
        long singing = Math.clamp(letters(lines.get(index).text()) * MS_PER_LETTER + 300, 400, Math.max(400, gap - 150));
        return Math.clamp((positionMs - start) / (float) singing, 0, 1);
    }

    public static int wordAt(String text, float sung) {
        float fill = sung * letters(text);
        int index = 0;
        int seen = 0;
        for (String word : words(text)) {
            seen += word.length();
            if (fill < seen) return index;
            index++;
        }
        return index;
    }

    /**
     * Splits a line into the pieces a reader sees as one unit. Latin runs break on spaces, while Han, kana and
     * fullwidth text has no spaces to break on, so every ideograph becomes its own piece and the punctuation that
     * may never open a line sticks to the piece before it.
     */
    public static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            int codepoint = text.codePointAt(i);
            i += Character.charCount(codepoint);
            if (Character.isWhitespace(codepoint)) {
                if (!run.isEmpty()) words.add(run.toString());
                run.setLength(0);
                continue;
            }
            if (clinging(codepoint)) {
                if (!run.isEmpty()) run.appendCodePoint(codepoint);
                else if (!words.isEmpty()) words.set(words.size() - 1, words.getLast() + Character.toString(codepoint));
                else words.add(Character.toString(codepoint));
                continue;
            }
            if (!ideographic(codepoint)) {
                run.appendCodePoint(codepoint);
                continue;
            }
            if (!run.isEmpty()) words.add(run.toString());
            run.setLength(0);
            words.add(Character.toString(codepoint));
        }
        if (!run.isEmpty()) words.add(run.toString());
        return words;
    }

    /** Whether a piece stands on its own as a wide glyph, so neighbours need no space between them. */
    public static boolean ideographic(String word) {
        return !word.isEmpty() && (ideographic(word.codePointAt(0)) || clinging(word.codePointAt(0)));
    }

    private static boolean ideographic(int codepoint) {
        Character.UnicodeScript script = Character.UnicodeScript.of(codepoint);
        if (script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA) return true;
        Character.UnicodeBlock block = Character.UnicodeBlock.of(codepoint);
        return block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS;
    }

    private static boolean clinging(int codepoint) {
        return "、。，．！？：；…―〜ー々ゝゞ」』）】〉》〕｝".indexOf(codepoint) >= 0;
    }

    public static int letters(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) if (!Character.isWhitespace(text.charAt(i))) count++;
        return Math.max(1, count);
    }

    private static String key(MediaSession.Track track) {
        return track.artist() + "\n" + track.title() + "\n" + track.durationMs() / 2000;
    }

    private static Song find(String artist, String title, long durationMs) {
        String cleanTitle = cleanTitle(title);
        String cleanArtist = cleanArtist(artist);
        try {
            Song exact = exact(cleanArtist, cleanTitle, durationMs);
            if (exact != null) return exact;
            Song searched = best(search("track_name=" + MusicHttp.encode(cleanTitle) + "&artist_name=" + MusicHttp.encode(cleanArtist)),
                cleanArtist, cleanTitle, durationMs);
            if (searched != null) return searched;
            Song loose = best(search("q=" + MusicHttp.encode((cleanArtist + " " + cleanTitle).trim())), cleanArtist, cleanTitle, durationMs);
            return loose != null ? loose : Song.MISSING;
        } catch (IOException e) {
            dev.lib.Trace.warn("lyrics", "lookup failed for \"" + artist + " - " + title + "\": " + e.getMessage());
            return Song.MISSING;
        }
    }

    private static @Nullable Song exact(String artist, String title, long durationMs) throws IOException {
        if (artist.isEmpty() || durationMs <= 0) return null;
        String url = API + "get?artist_name=" + MusicHttp.encode(artist) + "&track_name=" + MusicHttp.encode(title)
            + "&duration=" + Math.round(durationMs / 1000.0);
        try {
            return parse(MusicHttp.object(MusicHttp.request(url).setHeader("User-Agent", AGENT).GET().build()));
        } catch (MusicHttp.StatusException e) {
            if (e.status == 404) return null;
            throw e;
        }
    }

    private static JsonArray search(String query) throws IOException {
        JsonElement found = MusicHttp.json(MusicHttp.request(API + "search?" + query).setHeader("User-Agent", AGENT).GET().build());
        return found.isJsonArray() ? found.getAsJsonArray() : new JsonArray();
    }

    private static @Nullable Song best(JsonArray hits, String artist, String title, long durationMs) {
        JsonObject pick = null;
        float pickScore = Float.NEGATIVE_INFINITY;
        String wantedTitle = squash(title);
        String wantedArtist = squash(artist);
        for (JsonElement element : hits) {
            if (!element.isJsonObject()) continue;
            JsonObject hit = element.getAsJsonObject();
            boolean synced = !MusicHttp.string(hit, "syncedLyrics").isBlank();
            if (!synced && MusicHttp.string(hit, "plainLyrics").isBlank()) continue;
            String hitTitle = squash(cleanTitle(MusicHttp.string(hit, "trackName")));
            if (!hitTitle.contains(wantedTitle) && !wantedTitle.contains(hitTitle)) continue;
            long hitDuration = Math.round(hit.has("duration") && !hit.get("duration").isJsonNull() ? hit.get("duration").getAsDouble() * 1000 : -1);
            long off = durationMs > 0 && hitDuration > 0 ? Math.abs(hitDuration - durationMs) : DURATION_SLACK_MS / 2;
            if (off > DURATION_SLACK_MS * 3) continue;
            float score = (synced ? 4 : 0) - off / 1000f * 0.4f;
            if (hitTitle.equals(wantedTitle)) score += 2;
            if (!wantedArtist.isEmpty() && squash(MusicHttp.string(hit, "artistName")).contains(wantedArtist)) score += 3;
            if (score > pickScore) {
                pickScore = score;
                pick = hit;
            }
        }
        return pick == null ? null : parse(pick);
    }

    private static @Nullable Song parse(JsonObject hit) {
        List<Line> synced = synced(MusicHttp.string(hit, "syncedLyrics"));
        if (!synced.isEmpty()) return new Song(State.SYNCED, synced);
        String plain = MusicHttp.string(hit, "plainLyrics");
        if (plain.isBlank()) return null;
        List<Line> lines = new ArrayList<>();
        for (String text : plain.split("\\R")) {
            String trimmed = text.trim();
            if (!trimmed.isEmpty()) lines.add(new Line(-1, trimmed));
        }
        return lines.isEmpty() ? null : new Song(State.PLAIN, List.copyOf(lines));
    }

    static List<Line> synced(String lrc) {
        List<Line> lines = new ArrayList<>();
        for (String raw : lrc.split("\\R")) {
            Matcher stamp = STAMP.matcher(raw);
            List<Long> starts = new ArrayList<>();
            int textFrom = 0;
            while (stamp.find() && stamp.start() == textFrom) {
                long minutes = Long.parseLong(stamp.group(1));
                long seconds = Long.parseLong(stamp.group(2));
                String fraction = stamp.group(3) == null ? "0" : stamp.group(3);
                long millis = Long.parseLong((fraction + "00").substring(0, 3));
                starts.add(minutes * 60_000 + seconds * 1000 + millis);
                textFrom = stamp.end();
            }
            String text = raw.substring(textFrom).trim();
            if (text.isEmpty()) continue;
            for (long start : starts) lines.add(new Line(start, text));
        }
        lines.sort((a, b) -> Long.compare(a.startMs(), b.startMs()));
        return List.copyOf(lines);
    }

    static String cleanTitle(String title) {
        String cut = NOISE.matcher(title).replaceAll("");
        cut = TAIL.matcher(cut).replaceAll("");
        cut = FEAT.matcher(cut).replaceAll("");
        return cut.trim().isEmpty() ? title.trim() : cut.trim();
    }

    static String cleanArtist(String artist) {
        String first = artist.split("\\s*(?:,|&|;| x | X | feat\\.? | ft\\.? |/)\\s*")[0];
        return first.trim();
    }

    private static String squash(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", "");
    }
}
