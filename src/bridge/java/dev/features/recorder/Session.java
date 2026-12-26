package dev.features.recorder;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.locks.LockSupport;

final class Session {
    private static final int AUDIO_IDLE_BYTES = AudioSink.SAMPLE_RATE * AudioSink.CHANNELS * 2 / 10;

    final Recorder owner;
    final Path file;
    final int width;
    final int height;
    final int fps;
    final int quality;
    final long periodNs;
    final long startNs;

    final Frame[] frames;
    final FrameRing free;
    final FrameRing encode;
    private final AtomicReferenceArray<Frame> done;
    private final int doneMask;
    final @Nullable PcmBuffer audio;

    volatile boolean stopRequested;
    private volatile long endTicket;
    private volatile long endIndex;

    volatile boolean failed;
    volatile @Nullable String error;
    volatile boolean complete;
    volatile long written;
    volatile long repeats;
    volatile long bytes;

    private final Thread writer;
    private final Thread[] workers;

    Session(Recorder owner, Path file, int width, int height, int fps, int quality, boolean withAudio) {
        this.owner = owner;
        this.file = file;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.quality = quality;
        this.periodNs = 1_000_000_000L / fps;
        this.audio = withAudio ? new PcmBuffer() : null;

        int cores = Runtime.getRuntime().availableProcessors();
        int workerCount = Math.min(3, Math.max(1, cores - 2));
        int poolSize = workerCount * 2 + 2;
        frames = new Frame[poolSize];
        free = new FrameRing(poolSize);
        encode = new FrameRing(poolSize);
        int doneCapacity = Integer.highestOneBit(Math.max(2, poolSize - 1)) << 1;
        done = new AtomicReferenceArray<>(doneCapacity);
        doneMask = doneCapacity - 1;
        try {
            for (int i = 0; i < poolSize; i++) {
                frames[i] = new Frame(width, height);
                free.offer(frames[i]);
            }
        } catch (RuntimeException | OutOfMemoryError e) {
            for (Frame frame : frames) if (frame != null) frame.free();
            throw e;
        }

        writer = new Thread(this::writeLoop, "ruhtles-rec-writer");
        writer.setDaemon(true);
        workers = new Thread[workerCount];
        for (int i = 0; i < workerCount; i++) {
            Thread worker = new Thread(new JpegWorker(this), "ruhtles-rec-jpeg-" + (i + 1));
            worker.setDaemon(true);
            worker.setPriority(Thread.NORM_PRIORITY - 1);
            workers[i] = worker;
        }
        this.startNs = System.nanoTime();
    }

    void begin() {
        writer.start();
        for (Thread worker : workers) worker.start();
    }

    void requestStop(long endTicket, long endIndex) {
        this.endTicket = endTicket;
        this.endIndex = endIndex;
        stopRequested = true;
        if (audio != null) audio.close();
        wakeWorkers();
        LockSupport.unpark(writer);
    }

    void wakeWorkers() {
        for (Thread worker : workers) LockSupport.unpark(worker);
    }

    void finished(Frame frame) {
        done.set((int) (frame.ticket & doneMask), frame);
        LockSupport.unpark(writer);
    }

    float load() {
        return 1.0F - free.size() / (float) frames.length;
    }

    private void fail(Throwable t) {
        if (failed) return;
        String message = t.getMessage();
        error = message == null || message.isBlank() ? t.getClass().getSimpleName() : message;
        failed = true;
    }

    private void writeLoop() {
        AviWriter avi = null;
        byte[] pcm = audio != null ? new byte[AudioSink.SAMPLE_RATE * AudioSink.CHANNELS * 2 / 2] : null;
        try {
            Files.createDirectories(file.getParent());
            avi = new AviWriter(file, width, height, fps, audio != null);
        } catch (IOException | RuntimeException e) {
            fail(e);
        }

        long next = 0;
        while (true) {
            int slot = (int) (next & doneMask);
            Frame frame = done.get(slot);
            if (frame != null && frame.ticket == next) {
                done.set(slot, null);
                next++;
                if (avi != null && !failed && !frame.failed) {
                    try {
                        put(avi, frame, pcm);
                    } catch (IOException | RuntimeException e) {
                        fail(e);
                    }
                }
                free.offer(frame);
                continue;
            }
            if (avi != null && !failed && audio != null && audio.available() >= AUDIO_IDLE_BYTES) {
                try {
                    drainAudio(avi, pcm);
                } catch (IOException | RuntimeException e) {
                    fail(e);
                }
            }
            if (stopRequested && next >= endTicket) break;
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }

        for (Thread worker : workers) {
            try {
                worker.join();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }

        if (avi != null) {
            try {
                if (!failed) {
                    while (avi.hasVideo() && avi.videoFrames() < endIndex + 1) {
                        avi.repeatVideo();
                        repeats++;
                    }
                    if (audio != null) drainAudio(avi, pcm);
                    avi.finish(avi.videoFrames() / (float) fps);
                    written = avi.videoFrames();
                    bytes = avi.position();
                }
            } catch (IOException | RuntimeException e) {
                fail(e);
            } finally {
                try {
                    avi.close();
                } catch (IOException e) {
                    fail(e);
                }
            }
            if (written == 0) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException ignored) {
                }
            }
        }

        for (Frame frame : frames) frame.free();
        complete = true;
        owner.sessionDone(this);
    }

    private void put(AviWriter avi, Frame frame, byte @Nullable [] pcm) throws IOException {
        long index = frame.videoIndex;
        if (index < avi.videoFrames()) return;
        while (avi.videoFrames() < index) {
            if (avi.hasVideo()) avi.repeatVideo();
            else avi.writeVideo(frame.jpeg, frame.jpegLength);
            repeats++;
        }
        avi.writeVideo(frame.jpeg, frame.jpegLength);
        if (audio != null && pcm != null) drainAudio(avi, pcm);
        written = avi.videoFrames();
        bytes = avi.position();
    }

    private void drainAudio(AviWriter avi, byte[] pcm) throws IOException {
        PcmBuffer source = audio;
        if (source == null) return;
        while (source.available() > 0) {
            int length = source.read(pcm);
            if (length <= 0) break;
            avi.writeAudio(pcm, length);
        }
        bytes = avi.position();
    }
}
