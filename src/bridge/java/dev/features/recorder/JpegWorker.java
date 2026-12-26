package dev.features.recorder;

import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryUtil;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

final class JpegWorker implements Runnable {
    private final Session session;
    private Frame current;
    private boolean overflow;

    JpegWorker(Session session) {
        this.session = session;
    }

    @Override
    public void run() {
        STBIWriteCallback callback = STBIWriteCallback.create(this::append);
        try {
            while (true) {
                Frame frame = session.encode.poll();
                if (frame == null) {
                    if (session.stopRequested && session.encode.size() == 0) return;
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(100));
                    continue;
                }
                if (!frame.failed) encode(frame, callback.address());
                session.finished(frame);
            }
        } finally {
            callback.free();
        }
    }

    private void encode(Frame frame, long callback) {
        current = frame;
        overflow = false;
        frame.jpegLength = 0;
        int ok;
        try {
            ok = STBImageWrite.nstbi_write_jpg_to_func(callback, 0L, session.width, session.height, 4, frame.pixels, session.quality);
        } catch (Throwable t) {
            ok = 0;
        }
        frame.failed = ok == 0 || overflow || frame.jpegLength == 0;
        current = null;
    }

    private void append(long context, long data, int size) {
        Frame frame = current;
        if (frame == null || overflow || size <= 0) return;
        int need = frame.jpegLength + size;
        if (need > frame.jpegCap) {
            int cap = Math.max(need, frame.jpegCap + frame.jpegCap / 2);
            long grown = MemoryUtil.nmemRealloc(frame.jpeg, cap);
            if (grown == 0L) {
                overflow = true;
                return;
            }
            frame.jpeg = grown;
            frame.jpegCap = cap;
        }
        MemoryUtil.memCopy(data, frame.jpeg + frame.jpegLength, size);
        frame.jpegLength = need;
    }
}
