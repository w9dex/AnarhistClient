package dev.features.music;

import dev.features.music.MusicLibrary.Track;
import dev.features.music.source.MusicSource;
import dev.features.music.source.SoundCloud;
import dev.features.music.source.YandexMusic;
import fr.delthas.javamp3.Sound;
import org.jspecify.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MusicPlayer {
    private static final MusicPlayer INSTANCE = new MusicPlayer();
    private static final int MAX_FAILURES = 4;

    public enum Station {
        FOR_YOU("For You"), WAVE("My Wave"), MIX("Mix"), DISCOVER("Discover"), SOUNDCLOUD("SoundCloud"), FAVORITES("Likes"), NONE("Queue");

        public final String title;

        Station(String title) {
            this.title = title;
        }
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ruhtles music");
        thread.setDaemon(true);
        return thread;
    });
    private final List<Track> queue = new ArrayList<>();
    private int index = -1;
    private Station station = Station.NONE;
    private boolean refilling;
    private int failures;

    private volatile @Nullable Track current;
    private volatile boolean paused;
    private volatile boolean loading;
    private volatile long startMs;
    private volatile long playedMs;
    private volatile long lengthBytes = -1;
    private volatile @Nullable String error;
    private volatile int generation;
    private volatile int trackVersion;
    private volatile float volume = 0.7f;
    private volatile @Nullable SourceDataLine line;
    private final Object pauseLock = new Object();
    private final AudioMeter meter = new AudioMeter();

    public static MusicPlayer get() {
        return INSTANCE;
    }

    private MusicPlayer() {
        float saved = MusicAccounts.get().volume;
        if (saved >= 0) volume = saved;
    }

    public @Nullable Track current() {
        return current;
    }

    public boolean active() {
        return current != null;
    }

    public boolean playing() {
        return current != null && !paused && !loading;
    }

    public boolean loading() {
        return loading;
    }

    public @Nullable String error() {
        return error;
    }

    public long position() {
        return startMs + playedMs;
    }

    public long duration() {
        Track track = current;
        return track == null ? -1 : track.durationMs();
    }

    public int trackVersion() {
        return trackVersion;
    }

    public synchronized Station station() {
        return station;
    }

    public synchronized List<Track> upcoming() {
        if (index + 1 >= queue.size()) return List.of();
        return List.copyOf(queue.subList(index + 1, queue.size()));
    }

    public float volume() {
        return volume;
    }

    public float levels(float[] out) {
        SourceDataLine output = line;
        if (output == null || !playing()) {
            java.util.Arrays.fill(out, 0);
            return 0;
        }
        return meter.read(output.getLongFramePosition(), out);
    }

    public void volume(float value) {
        volume = Math.clamp(value, 0, 1);
        applyVolume(line);
        MusicAccounts accounts = MusicAccounts.get();
        accounts.volume = volume;
        accounts.saveLater();
    }

    public static boolean available(Station station) {
        return switch (station) {
            case WAVE -> YandexMusic.get().available();
            case FAVORITES -> !MusicTaste.get().allLikes().isEmpty();
            default -> true;
        };
    }

    public void start(Station next) {
        dev.lib.Trace.log("music", "station " + next);
        synchronized (this) {
            station = next;
            queue.clear();
            index = -1;
            failures = 0;
        }
        error = null;
        loading = true;
        refill(true);
    }

    public void playList(List<Track> tracks, int at) {
        if (at < 0 || at >= tracks.size()) return;
        Track skipped = current;
        long heard = position();
        Track target;
        synchronized (this) {
            station = Station.NONE;
            queue.clear();
            queue.addAll(tracks.subList(at, tracks.size()));
            index = 0;
            failures = 0;
            target = queue.get(0);
        }
        error = null;
        if (skipped != null && !skipped.key().equals(target.key())) MusicTaste.get().skipped(skipped, heard);
        playTrack(target);
    }

    public void jump(int upcomingIndex) {
        Track skipped = current;
        long heard = position();
        Track target;
        synchronized (this) {
            int at = index + 1 + upcomingIndex;
            if (at < 0 || at >= queue.size()) return;
            index = at;
            target = queue.get(at);
        }
        feedback("skip", skipped, heard);
        if (skipped != null) MusicTaste.get().skipped(skipped, heard);
        playTrack(target);
    }

    public void toggle() {
        if (current == null) {
            if (station == Station.NONE) start(available(Station.WAVE) ? Station.WAVE : Station.MIX);
            return;
        }
        paused = !paused;
        synchronized (pauseLock) {
            pauseLock.notifyAll();
        }
    }

    public void next() {
        Track skipped = current;
        long heard = position();
        feedback("skip", skipped, heard);
        if (skipped != null) MusicTaste.get().skipped(skipped, heard);
        advance();
    }

    public void previous() {
        Track target = null;
        synchronized (this) {
            if (position() < 3000 && index > 0) {
                index--;
                target = queue.get(index);
            }
        }
        if (target != null) playTrack(target);
        else if (current != null) seek(0);
    }

    public void seek(float fraction) {
        Track track = current;
        if (track == null || track.durationMs() <= 0) return;
        long ms = (long) (Math.clamp(fraction, 0, 1) * track.durationMs());
        playTrack(track, ms, false);
    }

    public void stop() {
        generation++;
        current = null;
        loading = false;
        synchronized (this) {
            station = Station.NONE;
            queue.clear();
            index = -1;
        }
        synchronized (pauseLock) {
            pauseLock.notifyAll();
        }
    }

    private void advance() {
        Track target = null;
        synchronized (this) {
            if (index + 1 < queue.size()) {
                index++;
                target = queue.get(index);
            }
        }
        if (target != null) {
            playTrack(target);
            refill(false);
        } else {
            loading = true;
            refill(true);
        }
    }

    private void refill(boolean thenPlay) {
        Station source;
        Track seed;
        synchronized (this) {
            if (refilling || station == Station.NONE) return;
            if (!thenPlay && queue.size() - index > 3) return;
            refilling = true;
            source = station;
            seed = current;
        }
        worker.execute(() -> {
            List<Track> fresh = List.of();
            try {
                fresh = fetch(source, seed);
            } catch (Exception e) {
                dev.lib.Trace.error("music", "could not fill the queue of " + source, e);
                error = message(e);
            }
            dev.lib.Trace.log("music", "queue of " + source + " got " + fresh.size() + " tracks");
            Track first = null;
            synchronized (this) {
                refilling = false;
                if (station != source) return;
                for (Track track : fresh) {
                    String key = track.key();
                    if (queue.stream().noneMatch(t -> t.key().equals(key))) queue.add(track);
                }
                if (thenPlay && index + 1 < queue.size()) {
                    index++;
                    first = queue.get(index);
                }
            }
            if (first != null) playTrack(first);
            else if (thenPlay) loading = false;
        });
    }

    private List<Track> fetch(Station source, @Nullable Track seed) throws IOException {
        return switch (source) {
            case WAVE -> YandexMusic.get().wave(seed != null && YandexMusic.ID.equals(seed.source()) ? seed : null);
            case SOUNDCLOUD -> seed != null && SoundCloud.ID.equals(seed.source()) ? SoundCloud.get().related(seed) : SoundCloud.get().trending();
            case FAVORITES -> {
                List<Track> likes = new ArrayList<>(MusicTaste.get().allLikes());
                Collections.shuffle(likes);
                likes.sort(java.util.Comparator.comparingDouble(t -> MusicTaste.get().penalty(t) > 1 ? 1 : 0));
                yield likes.size() > 200 ? new ArrayList<>(likes.subList(0, 200)) : likes;
            }
            case FOR_YOU -> MusicRadio.forYou(seed);
            case DISCOVER -> MusicRadio.discover(seed);
            case MIX -> mix(seed);
            case NONE -> List.of();
        };
    }

    private static List<Track> mix(@Nullable Track seed) throws IOException {
        List<Track> yandex = new ArrayList<>();
        List<Track> soundcloud = new ArrayList<>();
        IOException failure = null;
        if (YandexMusic.get().available()) {
            try {
                yandex.addAll(YandexMusic.get().wave(seed != null && YandexMusic.ID.equals(seed.source()) ? seed : null));
            } catch (IOException e) {
                failure = e;
            }
        }
        try {
            soundcloud.addAll(seed != null && SoundCloud.ID.equals(seed.source()) ? SoundCloud.get().related(seed) : SoundCloud.get().trending());
        } catch (IOException e) {
            failure = e;
        }
        if (yandex.isEmpty() && soundcloud.isEmpty() && failure != null) throw failure;
        Collections.shuffle(soundcloud);
        List<Track> mixed = new ArrayList<>();
        Iterator<Track> a = yandex.iterator();
        Iterator<Track> b = soundcloud.iterator();
        while (a.hasNext() || b.hasNext()) {
            if (a.hasNext()) mixed.add(a.next());
            if (b.hasNext()) mixed.add(b.next());
        }
        return mixed.size() > 12 ? mixed.subList(0, 12) : mixed;
    }

    private void playTrack(Track track) {
        playTrack(track, 0, true);
    }

    private synchronized void playTrack(Track track, long fromMs, boolean fresh) {
        int run = ++generation;
        current = track;
        paused = false;
        loading = true;
        error = null;
        startMs = fromMs;
        playedMs = 0;
        if (fresh) {
            trackVersion++;
            lengthBytes = -1;
        }
        synchronized (pauseLock) {
            pauseLock.notifyAll();
        }
        Thread thread = new Thread(() -> play(track, fromMs, fresh, run), "ruhtles music playback");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY - 1);
        thread.start();
    }

    private void play(Track track, long fromMs, boolean fresh, int run) {
        boolean finished = false;
        SourceDataLine output = null;
        dev.lib.Trace.log("music", "play " + track.source() + " " + track.id() + " \"" + track.artist() + " - " + track.title() + "\"" + (fromMs > 0 ? " from " + fromMs + " ms" : ""));
        try {
            MusicSource.Stream stream = stream(track);
            dev.lib.Trace.log("music", "stream " + stream.kind() + " " + MusicHttp.safe(stream.url()));
            if (run != generation) return;
            if (fresh) {
                MusicLibrary.get().played(track);
                MusicTaste.get().started(track);
                feedback("trackStarted", track, 0);
            }
            InputStream input = stream.kind() == MusicSource.Kind.HLS ? hls(stream.url()) : open(stream.url(), fromMs, track);
            try (Sound sound = new Sound(new BufferedInputStream(input, 1 << 16))) {
                AudioFormat format = sound.getAudioFormat();
                dev.lib.Trace.log("music", "decoding " + format);
                output = AudioSystem.getSourceDataLine(format);
                int frame = format.getFrameSize();
                int bufferBytes = (int) (format.getSampleRate() * frame / 4) / frame * frame;
                output.open(format, bufferBytes);
                meter.reset(format);
                applyVolume(output);
                line = output;
                output.start();
                dev.lib.Trace.log("music", "line open: " + output.getLineInfo() + ", buffer " + output.getBufferSize() + " bytes");
                if (stream.kind() == MusicSource.Kind.HLS && fromMs > 0) skipDecoded(sound, format, fromMs, run);
                loading = false;
                failures = 0;
                byte[] buffer = new byte[Math.max(4096, bufferBytes / 4) / frame * frame];
                while (run == generation) {
                    if (paused) {
                        output.stop();
                        synchronized (pauseLock) {
                            while (paused && run == generation) pauseLock.wait(250);
                        }
                        if (run != generation) break;
                        output.start();
                    }
                    int read = sound.read(buffer, 0, buffer.length);
                    if (read < 0) {
                        finished = true;
                        break;
                    }
                    meter.feed(buffer, read);
                    output.write(buffer, 0, read);
                    playedMs = output.getMicrosecondPosition() / 1000;
                }
                if (finished && run == generation) output.drain();
            }
        } catch (Exception e) {
            if (run == generation) {
                dev.lib.Trace.error("music", "could not play " + track.artist() + " - " + track.title(), e);
                error = message(e);
                loading = false;
                if (++failures <= MAX_FAILURES) finished = true;
                else paused = true;
            }
        } finally {
            if (output != null) {
                output.stop();
                output.close();
                if (line == output) line = null;
            }
        }
        dev.lib.Trace.log("music", (run == generation ? finished ? "finished " : "stopped " : "left ") + track.title() + " at " + position() + " ms");
        if (finished && run == generation) {
            if (error == null) {
                feedback("trackFinished", track, position());
                MusicTaste.get().finished(track);
            }
            advance();
        }
    }

    private static MusicSource.Stream stream(Track track) throws IOException {
        if (YandexMusic.ID.equals(track.source())) return YandexMusic.get().stream(track);
        if (SoundCloud.ID.equals(track.source())) return SoundCloud.get().stream(track);
        List<MusicSource> sources = YandexMusic.get().available() ? List.of(YandexMusic.get(), SoundCloud.get()) : List.of(SoundCloud.get());
        for (MusicSource source : sources) {
            Track found = MusicRadio.resolve(track, source);
            if (found != null) return source.stream(found);
        }
        throw new IOException("not found on Yandex Music or SoundCloud");
    }

    private InputStream open(String url, long fromMs, Track track) throws IOException {
        var builder = MusicHttp.request(url).timeout(java.time.Duration.ofSeconds(20));
        long length = lengthBytes;
        if (fromMs > 0 && length > 0 && track.durationMs() > 0) builder.header("Range", "bytes=" + length * fromMs / track.durationMs() + "-");
        try {
            HttpResponse<InputStream> response = MusicHttp.CLIENT.send(builder.GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() / 100 != 2) {
                response.body().close();
                throw new MusicHttp.StatusException(response.statusCode(), url);
            }
            if (fromMs <= 0) lengthBytes = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            else if (response.statusCode() != 206) startMs = 0;
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    private static InputStream hls(String url) throws IOException {
        String playlist = MusicHttp.text(MusicHttp.request(url).GET().build());
        List<String> segments = new ArrayList<>();
        java.net.URI base = java.net.URI.create(url);
        for (String line : playlist.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) segments.add(base.resolve(trimmed).toString());
        }
        if (segments.isEmpty()) throw new IOException("empty playlist");
        Iterator<String> next = segments.iterator();
        return new SequenceInputStream(new Enumeration<>() {
            @Override
            public boolean hasMoreElements() {
                return next.hasNext();
            }

            @Override
            public InputStream nextElement() {
                try {
                    return new java.io.ByteArrayInputStream(MusicHttp.bytes(next.next()));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
        });
    }

    private void skipDecoded(Sound sound, AudioFormat format, long ms, int run) throws IOException {
        long bytes = (long) (format.getSampleRate() * ms / 1000) * format.getFrameSize();
        byte[] scratch = new byte[1 << 15];
        while (bytes > 0 && run == generation) {
            int read = sound.read(scratch, 0, (int) Math.min(scratch.length, bytes));
            if (read < 0) return;
            bytes -= read;
        }
    }

    private void applyVolume(@Nullable SourceDataLine output) {
        if (output == null || !output.isControlSupported(FloatControl.Type.MASTER_GAIN)) return;
        FloatControl gain = (FloatControl) output.getControl(FloatControl.Type.MASTER_GAIN);
        float v = volume;
        float db = v <= 0.001f ? gain.getMinimum() : (float) (20 * Math.log10(v * v));
        gain.setValue(Math.clamp(db, gain.getMinimum(), gain.getMaximum()));
    }

    private void feedback(String type, @Nullable Track track, long positionMs) {
        if (track == null || !YandexMusic.ID.equals(track.source())) return;
        Station now = station();
        if (now != Station.WAVE && now != Station.MIX) return;
        worker.execute(() -> YandexMusic.get().feedback(type, track, positionMs / 1000.0));
    }

    private static String message(Exception e) {
        String text = e.getMessage();
        if (text == null || text.isBlank()) text = e.getClass().getSimpleName();
        if (text.toLowerCase(Locale.ROOT).startsWith("status 4")) return "the service refused the track";
        return text.length() > 90 ? text.substring(0, 90) + "…" : text;
    }
}
