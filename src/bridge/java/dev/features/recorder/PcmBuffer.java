package dev.features.recorder;

import java.nio.ByteBuffer;

final class PcmBuffer implements AudioSink {
    private static final int FRAME = CHANNELS * 2;

    private final byte[] ring = new byte[SAMPLE_RATE * FRAME * 4];
    private volatile long head;
    private volatile long tail;
    private volatile boolean open = true;
    private volatile long lost;

    @Override
    public void write(ByteBuffer pcm, int frames) {
        if (!open || frames <= 0) return;
        int length = Math.min(pcm.remaining(), frames * FRAME) / FRAME * FRAME;
        synchronized (this) {
            long t = tail;
            int free = ring.length - (int) (t - head);
            if (length > free) {
                lost += length - free;
                length = free / FRAME * FRAME;
            }
            if (length <= 0) return;
            int at = (int) (t % ring.length);
            int first = Math.min(length, ring.length - at);
            int position = pcm.position();
            pcm.get(position, ring, at, first);
            if (first < length) pcm.get(position + first, ring, 0, length - first);
            tail = t + length;
        }
    }

    int available() {
        return (int) (tail - head);
    }

    int read(byte[] dst) {
        long h = head;
        int length = Math.min(dst.length, (int) (tail - h)) / FRAME * FRAME;
        if (length <= 0) return 0;
        int at = (int) (h % ring.length);
        int first = Math.min(length, ring.length - at);
        System.arraycopy(ring, at, dst, 0, first);
        if (first < length) System.arraycopy(ring, 0, dst, first, length - first);
        head = h + length;
        return length;
    }

    void close() {
        open = false;
    }

    long lost() {
        return lost;
    }
}
