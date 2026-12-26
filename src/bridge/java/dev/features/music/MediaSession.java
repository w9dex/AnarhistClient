package dev.features.music;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.boot.Ruhtles;
import dev.redstones.mediaplayerinfo.MediaPlayerInfo;
import dev.features.music.MediaHelperMain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class MediaSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MediaSession INSTANCE = new MediaSession();
    private static final Identifier COVER = Identifier.fromNamespaceAndPath(Ruhtles.MOD_ID, "dynamic/cover");
    private static final long POLL_MS = 500;
    private static final long IDLE_STOP_MS = 15_000;
    private static final long DRIFT_MS = 1_500;

    public record Track(String owner, String title, String artist, long positionMs, long durationMs, boolean playing, int coverVersion, long anchoredAt) {
        public long position() {
            if (!playing) return positionMs;
            long now = positionMs + System.currentTimeMillis() - anchoredAt;
            return durationMs > 0 ? Math.clamp(now, 0, durationMs) : Math.max(now, 0);
        }
    }

    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Ruhtles media");
        thread.setDaemon(true);
        return thread;
    });

    private volatile @Nullable Track track;
    private volatile byte @Nullable [] coverPng;
    private volatile long lastAsked;
    private volatile boolean broken;
    private @Nullable ScheduledFuture<?> polling;
    private int coverVersion;

    private int loadedCover = -1;
    private boolean hasCover;

    private MediaSession() {
    }

    public static MediaSession get() {
        return INSTANCE;
    }

    public @Nullable Track track() {
        dev.features.music.MusicPlayer player = dev.features.music.MusicPlayer.get();
        dev.features.music.MusicLibrary.Track own = player.current();
        if (own != null) {
            String owner = dev.features.music.source.YandexMusic.ID.equals(own.source()) ? "Yandex Music" : "SoundCloud";
            return new Track(owner, own.title(), own.artist(), player.position(), own.durationMs(), player.playing(), -1 - player.trackVersion(),
                System.currentTimeMillis());
        }
        lastAsked = System.currentTimeMillis();
        if (!broken) ensurePolling();
        return track;
    }

    public @Nullable Identifier cover() {
        dev.features.music.MusicLibrary.Track own = dev.features.music.MusicPlayer.get().current();
        if (own != null) return dev.features.music.MusicLibrary.get().cover(own);
        Track current = track;
        if (current == null) return null;
        if (current.coverVersion() != loadedCover) {
            loadedCover = current.coverVersion();
            loadCover(coverPng);
        }
        return hasCover ? COVER : null;
    }

    public @Nullable Track systemTrack() {
        lastAsked = System.currentTimeMillis();
        if (!broken) ensurePolling();
        return track;
    }

    public @Nullable Identifier systemCover() {
        Track current = track;
        if (current == null) return null;
        if (current.coverVersion() != loadedCover) {
            loadedCover = current.coverVersion();
            loadCover(coverPng);
        }
        return hasCover ? COVER : null;
    }

    public void toggleSystem() {
        control("play");
    }

    public void nextSystem() {
        control("next");
    }

    public void previousSystem() {
        control("prev");
    }

    public void togglePlayback() {
        if (dev.features.music.MusicPlayer.get().active()) {
            dev.features.music.MusicPlayer.get().toggle();
            return;
        }
        control("play");
    }

    public void pauseSystem() {
        Track system = track;
        if (system != null && system.playing()) control("play");
    }

    public void next() {
        if (dev.features.music.MusicPlayer.get().active()) {
            dev.features.music.MusicPlayer.get().next();
            return;
        }
        control("next");
    }

    public void previous() {
        if (dev.features.music.MusicPlayer.get().active()) {
            dev.features.music.MusicPlayer.get().previous();
            return;
        }
        control("prev");
    }

    public void volume(boolean up) {
        if (broken) return;
        executor.execute(() -> {
            try {
                if (ensureHelper()) request(up ? "vol up" : "vol down");
            } catch (Throwable t) {
                LOGGER.debug("Could not change the volume", t);
            }
        });
    }

    private volatile float systemVolume = -1;
    private volatile long volumeRead;
    private volatile boolean volumeBusy;
    private volatile float volumeWanted = -1;

    public float systemVolume() {
        if (broken || !hasVolume()) return -1;
        long now = System.currentTimeMillis();
        if (!volumeBusy && now - volumeRead > 600) {
            volumeRead = now;
            volumeBusy = true;
            try {
                executor.execute(() -> {
                    try {
                        if (ensureHelper()) {
                            String answer = request("vget");
                            if (answer.startsWith("v ") && volumeWanted < 0) systemVolume = Float.parseFloat(answer.substring(2).trim());
                        }
                    } catch (Throwable t) {
                        LOGGER.debug("Could not read the volume", t);
                    } finally {
                        volumeBusy = false;
                    }
                });
            } catch (RuntimeException e) {
                volumeBusy = false;
            }
        }
        return systemVolume;
    }

    public void setSystemVolume(float level) {
        if (broken || !hasVolume()) return;
        float clamped = Math.clamp(level, 0f, 1f);
        systemVolume = clamped;
        volumeRead = System.currentTimeMillis();
        boolean queued = volumeWanted >= 0;
        volumeWanted = clamped;
        if (queued) return;
        try {
            executor.execute(() -> {
                float wanted = volumeWanted;
                volumeWanted = -1;
                if (wanted < 0) return;
                try {
                    if (ensureHelper()) request("vset " + wanted);
                } catch (Throwable t) {
                    LOGGER.debug("Could not set the volume", t);
                }
                volumeRead = System.currentTimeMillis();
            });
        } catch (RuntimeException e) {
            volumeWanted = -1;
        }
    }

    public static boolean hasVolume() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    public void stop() {
        executor.shutdownNow();
        Process process = helper;
        if (process != null) process.destroyForcibly();
    }

    private synchronized void ensurePolling() {
        if (polling == null || polling.isDone()) {
            polling = executor.scheduleWithFixedDelay(this::poll, 0, POLL_MS, TimeUnit.MILLISECONDS);
        }
    }

    private record Session(String owner, String title, String artist, long position, long duration, boolean playing, byte @Nullable [] art) {
    }

    private static final int MAX_RESTARTS = 8;
    private static final long RESTART_DELAY_MS = 3_000;

    private @Nullable Process helper;

    private int exitCode() {
        Process process = helper;
        try {
            return process == null || process.isAlive() ? -1 : process.exitValue();
        } catch (IllegalThreadStateException e) {
            return -1;
        }
    }
    private @Nullable BufferedWriter toHelper;
    private @Nullable BufferedReader fromHelper;
    private final Map<String, byte[]> artCache = new HashMap<>();
    private int restarts;
    private long nextStart;

    private boolean ensureHelper() throws IOException {
        if (helper != null && helper.isAlive()) return true;
        if (helper != null) {
            closeHelper();
            if (++restarts > MAX_RESTARTS) throw new IOException("the media helper keeps crashing");
            nextStart = System.currentTimeMillis() + RESTART_DELAY_MS;
        }
        if (System.currentTimeMillis() < nextStart) return false;

        String sep = File.pathSeparator;
        StringBuilder classpath = new StringBuilder(codeSource(MediaHelperMain.class)).append(sep).append(codeSource(MediaPlayerInfo.class));
        for (String name : new String[] {"kotlin.Unit", "kotlinx.serialization.KSerializer"}) {
            try {
                classpath.append(sep).append(codeSource(Class.forName(name, false, MediaPlayerInfo.class.getClassLoader())));
            } catch (ClassNotFoundException ignored) {
            }
        }
        Path bin = Path.of(System.getProperty("java.home"), "bin");
        Path java = bin.resolve("javaw.exe");
        if (!Files.exists(java)) java = bin.resolve("java");
        dev.lib.Trace.log("media", "starting the media helper JVM");
        ProcessBuilder builder = new ProcessBuilder(java.toString(), "-Xmx48m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1",
            "--enable-native-access=ALL-UNNAMED", "-cp", classpath.toString(), MediaHelperMain.class.getName());
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        helper = builder.start();
        toHelper = new BufferedWriter(new OutputStreamWriter(helper.getOutputStream(), StandardCharsets.UTF_8));
        fromHelper = new BufferedReader(new InputStreamReader(helper.getInputStream(), StandardCharsets.UTF_8));
        artCache.clear();
        return true;
    }

    private static String codeSource(Class<?> type) throws IOException {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        } catch (Exception e) {
            throw new IOException("cannot find where " + type.getName() + " comes from", e);
        }
    }

    private void closeHelper() {
        if (helper != null) helper.destroyForcibly();
        helper = null;
        toHelper = null;
        fromHelper = null;
    }

    private String request(String line) throws IOException {
        toHelper.write(line);
        toHelper.write('\n');
        toHelper.flush();
        String answer = fromHelper.readLine();
        if (answer == null) throw new EOFException("the media helper is gone");
        return answer;
    }

    private @Nullable List<Session> sessions() throws IOException {
        if (!ensureHelper()) return null;
        try {
            String head = request("poll");
            if (!head.startsWith("N ")) throw new IOException("bad answer from the media helper: " + head);
            int count = Integer.parseInt(head.substring(2).trim());
            Base64.Decoder b64 = Base64.getDecoder();
            List<Session> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String row = fromHelper.readLine();
                if (row == null) throw new EOFException("the media helper is gone");
                String[] f = row.split("\t", -1);
                if (f.length < 7) continue;
                String owner = new String(b64.decode(f[0]), StandardCharsets.UTF_8);
                byte[] art = switch (f[6]) {
                    case "-" -> {
                        artCache.remove(owner);
                        yield null;
                    }
                    case "=" -> artCache.get(owner);
                    default -> {
                        byte[] png = b64.decode(f[6]);
                        artCache.put(owner, png);
                        yield png;
                    }
                };
                list.add(new Session(owner, new String(b64.decode(f[1]), StandardCharsets.UTF_8), new String(b64.decode(f[2]), StandardCharsets.UTF_8),
                    Long.parseLong(f[3]), Long.parseLong(f[4]), Boolean.parseBoolean(f[5]), art));
            }
            return list;
        } catch (IOException e) {
            if (helper != null) helper.destroyForcibly();
            if (restarts < MAX_RESTARTS) {
                dev.lib.Trace.warn("media", "media helper lost (" + e + "), exit code " + exitCode() + ", restarting");
                return null;
            }
            throw e;
        }
    }

    private void poll() {
        if (System.currentTimeMillis() - lastAsked > IDLE_STOP_MS) {
            track = null;
            synchronized (this) {
                if (polling != null) polling.cancel(false);
            }
            closeHelper();
            return;
        }

        try {
            List<Session> sessions = sessions();
            if (sessions != null) update(pick(sessions, track));
        } catch (Throwable t) {
            broken = true;
            track = null;
            closeHelper();
            synchronized (this) {
                if (polling != null) polling.cancel(false);
            }
            dev.lib.Trace.error("media", "could not read the system media session, the music HUD stays empty", t);
        }
    }

    private static @Nullable Session pick(List<Session> sessions, @Nullable Track previous) {
        Session playing = null;
        for (Session session : sessions) {
            if (!session.playing()) continue;
            if (previous != null && session.owner().equals(previous.owner())) return session;
            if (playing == null) playing = session;
        }
        if (playing != null) return playing;
        if (previous != null) {
            for (Session session : sessions) {
                if (session.owner().equals(previous.owner())) return session;
            }
        }
        return sessions.isEmpty() ? null : sessions.getFirst();
    }

    private void update(@Nullable Session session) {
        if (session == null || session.title().isEmpty()) {
            track = null;
            return;
        }

        byte[] png = session.art();
        if (!Arrays.equals(coverPng, png)) {
            coverPng = png;
            coverVersion++;
        }

        long now = System.currentTimeMillis();
        long position = session.position() * 1000;
        long duration = session.duration() * 1000;
        Track previous = track;
        long anchoredAt = now;
        if (previous != null && previous.playing() == session.playing() && previous.title().equals(session.title())
            && Math.abs(previous.position() - position) < DRIFT_MS) {
            position = previous.positionMs();
            anchoredAt = previous.anchoredAt();
        }
        track = new Track(session.owner(), session.title(), session.artist(), position, duration, session.playing(), coverVersion, anchoredAt);
    }

    private void control(String op) {
        if (broken) return;
        executor.execute(() -> {
            try {
                List<Session> sessions = sessions();
                if (sessions == null) return;
                Session session = pick(sessions, track);
                if (session != null) {
                    request("ctl " + op + " " + Base64.getEncoder().encodeToString(session.owner().getBytes(StandardCharsets.UTF_8)));
                }
                List<Session> after = sessions();
                if (after != null) update(pick(after, track));
            } catch (Throwable t) {
                LOGGER.debug("Could not control the media session", t);
            }
        });
    }

    private void loadCover(byte @Nullable [] png) {
        Minecraft mc = Minecraft.getInstance();
        hasCover = false;
        if (png == null || png.length == 0) {
            mc.getTextureManager().release(COVER);
            return;
        }

        try {
            NativeImage image = NativeImage.read(png);
            mc.getTextureManager().register(COVER, new DynamicTexture(() -> "ruhtles cover", image));
            hasCover = true;
        } catch (Exception e) {
            LOGGER.debug("Could not read the cover", e);
            mc.getTextureManager().release(COVER);
        }
    }
}
